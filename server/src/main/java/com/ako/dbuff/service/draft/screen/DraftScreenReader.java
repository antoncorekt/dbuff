package com.ako.dbuff.service.draft.screen;

import com.ako.dbuff.dao.model.PlayerDomain;
import com.ako.dbuff.dao.repo.PlayerRepo;
import com.ako.dbuff.service.draft.DraftState;
import com.ako.dbuff.service.draft.DraftState.PoolCell;
import com.ako.dbuff.service.draft.DraftState.Recognised;
import com.ako.dbuff.service.draft.DraftState.Side;
import com.ako.dbuff.service.draft.screen.DraftScreenLayout.Column;
import com.ako.dbuff.service.ocr.DetectedText;
import com.ako.dbuff.service.ocr.TextDetector;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** Reads a screenshot of an Ability Draft before the first pick. */
@Slf4j
@Component
@RequiredArgsConstructor
public class DraftScreenReader {
  private static final int FEWEST_SKILLS = 40;
  // An 8K screen; a picture that claims to be larger is not decoded.
  private static final int LARGEST_HEIGHT = 4320;

  private final AbilityIconLibrary icons;
  private final HeroSkillLookup lookup;
  private final TextDetector textDetector;
  private final PlayerRepo players;

  public sealed interface Result {}

  public record Read(DraftState state) implements Result {
    /** The names read off the screen, the focus group's own included. */
    public List<String> names() {
      return state.players().stream().flatMap(player -> player.knownName().stream()).toList();
    }
  }

  public record Refused(Refusal reason) implements Result {}

  /** The screen is a draft, but the pool is too incomplete to advise on. */
  public record TooFewSkills(int recognised) implements Result {}

  public enum Refusal {
    NOT_A_PICTURE,
    UNSUPPORTED_SHAPE,
    NOT_A_DRAFT_SCREEN
  }

  private record Sides(Side left, Side right, Side firstTurn) {}

  private sealed interface Decoded {}

  private record Screen(BufferedImage image, DraftScreenLayout layout) implements Decoded {}

  private record Rejected(Refusal reason) implements Decoded {}

  /**
   * The text detector is asked once, and only for a picture that is not refused.
   *
   * @throws IllegalStateException if text detection is unavailable or reports an error
   */
  public Result read(byte[] image, Collection<Long> focusPlayerIds) {
    return switch (decode(image)) {
      case Rejected rejected -> new Refused(rejected.reason());
      case Screen screen -> read(image, screen.image(), screen.layout(), focusPlayerIds);
    };
  }

  /** The shape is checked from the header, before the picture itself is decoded. */
  private static Decoded decode(byte[] image) {
    try (ImageInputStream stream =
        ImageIO.createImageInputStream(new ByteArrayInputStream(image))) {
      Iterator<ImageReader> readers = ImageIO.getImageReaders(stream);
      if (!readers.hasNext()) {
        return new Rejected(Refusal.NOT_A_PICTURE);
      }
      ImageReader reader = readers.next();
      try {
        reader.setInput(stream);
        int height = reader.getHeight(0);
        Optional<DraftScreenLayout> layout = DraftScreenLayout.forSize(reader.getWidth(0), height);
        if (layout.isEmpty() || height > LARGEST_HEIGHT) {
          return new Rejected(Refusal.UNSUPPORTED_SHAPE);
        }
        return new Screen(reader.read(0), layout.get());
      } finally {
        reader.dispose();
      }
    } catch (IOException e) {
      // A damaged or cut off file.
      return new Rejected(Refusal.NOT_A_PICTURE);
    }
  }

  private Result read(
      byte[] image,
      BufferedImage screenshot,
      DraftScreenLayout layout,
      Collection<Long> focusPlayerIds) {
    Optional<Sides> sides = sides(screenshot, layout);
    if (sides.isEmpty()) {
      return new Refused(Refusal.NOT_A_DRAFT_SCREEN);
    }
    HeroSkillLookup.HeroSkills skills = lookup.read();
    List<PoolCell> pool =
        BoardReader.read(
            screenshot, layout, icons.signatures(), skills.byHero(), skills.ultimates());
    int recognised = (int) pool.stream().filter(Recognised.class::isInstance).count();
    if (recognised == 0) {
      return new Refused(Refusal.NOT_A_DRAFT_SCREEN);
    }
    if (recognised < FEWEST_SKILLS) {
      log.warn("No draft read: only {} of {} skills recognised", recognised, pool.size());
      return new TooFewSkills(recognised);
    }
    if (recognised < pool.size()) {
      log.info(
          "Draft read with {} of {} cells not recognised", pool.size() - recognised, pool.size());
    }
    DetectedText text = textDetector.detect(image);
    List<DraftState.Player> ten = players(text, screenshot, layout, sides.get(), focusPlayerIds);
    return new Read(new DraftState(pool, ten, sides.get().firstTurn()));
  }

  /** Empty when the turn strip or both columns show no side. */
  private static Optional<Sides> sides(BufferedImage screenshot, DraftScreenLayout layout) {
    Optional<Side> first = FirstSideReader.read(screenshot, layout);
    Optional<Side> left = FirstSideReader.ofColumn(screenshot, layout, Column.LEFT);
    Optional<Side> right = FirstSideReader.ofColumn(screenshot, layout, Column.RIGHT);
    // One column that shows its side tells the other's too.
    Optional<Side> leftSide = left.or(() -> right.map(DraftScreenReader::opposite));
    Optional<Side> rightSide = right.or(() -> left.map(DraftScreenReader::opposite));
    if (first.isEmpty() || leftSide.isEmpty() || leftSide.equals(rightSide)) {
      return Optional.empty();
    }
    return Optional.of(new Sides(leftSide.get(), rightSide.orElseThrow(), first.get()));
  }

  private static Side opposite(Side side) {
    return switch (side) {
      case RADIANT -> Side.DIRE;
      case DIRE -> Side.RADIANT;
    };
  }

  /** The five players of the left column and then the five of the right one. */
  private List<DraftState.Player> players(
      DetectedText text,
      BufferedImage screenshot,
      DraftScreenLayout layout,
      Sides sides,
      Collection<Long> focusPlayerIds) {
    List<String> names = new ArrayList<>();
    for (Column column : Column.values()) {
      for (int row = 0; row < DraftScreenLayout.PLAYER_ROWS; row++) {
        names.add(
            PlayerNameReader.read(
                    text, layout, screenshot.getWidth(), screenshot.getHeight(), column, row)
                .orElse(null));
      }
    }
    Collection<PlayerDomain> focus =
        focusPlayerIds.isEmpty() ? List.of() : players.findByAccountIds(focusPlayerIds);
    List<OptionalLong> accounts = FocusPlayerMatcher.match(names, focus);
    List<DraftState.Player> ten = new ArrayList<>();
    for (int i = 0; i < names.size(); i++) {
      OptionalLong account = accounts.get(i);
      ten.add(
          new DraftState.Player(
              i < DraftScreenLayout.PLAYER_ROWS ? sides.left() : sides.right(),
              i % DraftScreenLayout.PLAYER_ROWS,
              names.get(i),
              account.isPresent() ? account.getAsLong() : null,
              List.of(),
              null));
    }
    return ten;
  }
}
