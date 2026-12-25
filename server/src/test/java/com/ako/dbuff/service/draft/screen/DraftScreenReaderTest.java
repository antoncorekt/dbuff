package com.ako.dbuff.service.draft.screen;

import com.ako.dbuff.dao.model.PlayerDomain;
import com.ako.dbuff.dao.repo.PlayerRepo;
import com.ako.dbuff.service.draft.DraftState.Player;
import com.ako.dbuff.service.draft.DraftState.Recognised;
import com.ako.dbuff.service.draft.DraftState.Side;
import com.ako.dbuff.service.draft.screen.DraftScreenLayout.Box;
import com.ako.dbuff.service.draft.screen.DraftScreenLayout.Column;
import com.ako.dbuff.service.draft.screen.DraftScreenReader.Read;
import com.ako.dbuff.service.draft.screen.DraftScreenReader.Refusal;
import com.ako.dbuff.service.draft.screen.DraftScreenReader.Refused;
import com.ako.dbuff.service.draft.screen.DraftScreenReader.TooFewSkills;
import com.ako.dbuff.service.ocr.DetectedText;
import com.ako.dbuff.service.ocr.TextDetector;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DraftScreenReaderTest {
  private static final int HEROES = 12;

  private final AbilityIconLibrary icons = mock(AbilityIconLibrary.class);
  private final HeroSkillLookup lookup = mock(HeroSkillLookup.class);
  private final TextDetector detector = mock(TextDetector.class);
  private final PlayerRepo players = mock(PlayerRepo.class);
  private final DraftScreenReader reader = new DraftScreenReader(icons, lookup, detector, players);
  private final DraftScreenLayout layout = DraftScreenLayout.forSize(1920, 1080).orElseThrow();

  // Hero h has the regular skills h*10+1 to h*10+3 and the ultimate h*10+4.
  @BeforeEach
  void pool() {
    Map<Long, Set<Long>> heroSkills = new HashMap<>();
    Set<Long> ultimates = new HashSet<>();
    Map<Long, IconSignature> signatures = new HashMap<>();
    for (long hero = 1; hero <= HEROES; hero++) {
      Set<Long> skills = Set.of(hero * 10 + 1, hero * 10 + 2, hero * 10 + 3, hero * 10 + 4);
      heroSkills.put(hero, skills);
      ultimates.add(hero * 10 + 4);
      skills.forEach(id -> signatures.put(id, IconSignature.of(DrawnIcons.icon(id)).orElseThrow()));
    }
    when(lookup.read())
        .thenReturn(new HeroSkillLookup.HeroSkills(heroSkills, Set.copyOf(ultimates)));
    when(icons.signatures()).thenReturn(signatures);
    when(detector.detect(any())).thenReturn(new DetectedText(1920, 1080, List.of()));
  }

  /**
   * A draft screen on which Dire is left and begins; the first {@code blank} groups lack a cell.
   */
  private BufferedImage draftScreen(int blank) {
    BufferedImage screen = new BufferedImage(1920, 1080, BufferedImage.TYPE_INT_RGB);
    Graphics2D graphics = screen.createGraphics();
    Box tile = layout.firstTurnTile();
    graphics.setColor(Color.RED);
    graphics.drawRect(tile.x() + 4, tile.y() + 4, tile.width() - 9, tile.height() - 9);
    status(graphics, Column.LEFT, Color.RED);
    status(graphics, Column.RIGHT, Color.GREEN);
    List<Box> ultimates = layout.ultimates();
    List<Box> regulars = layout.regulars();
    for (int hero = 0; hero < HEROES; hero++) {
      draw(graphics, ultimates.get(hero), (hero + 1) * 10 + 4);
      for (int skill = 0; skill < 3; skill++) {
        if (skill > 0 || hero >= blank) {
          draw(graphics, regulars.get(hero * 3 + skill), (hero + 1) * 10 + skill + 1);
        }
      }
    }
    graphics.dispose();
    return screen;
  }

  private void status(Graphics2D graphics, Column column, Color colour) {
    graphics.setColor(colour);
    for (int row = 0; row < 5; row++) {
      Box line = layout.heroStatusLine(column, row);
      graphics.fillRect(line.x() + 20, line.y() + 5, 100, 10);
    }
  }

  private static void draw(Graphics2D graphics, Box cell, long id) {
    graphics.drawImage(DrawnIcons.icon(id), cell.x(), cell.y(), cell.width(), cell.height(), null);
  }

  private static DetectedText.Word word(String text, int x, int y) {
    return new DetectedText.Word(text, new DetectedText.Box(List.of(new DetectedText.Point(x, y))));
  }

  @Test
  void reads_the_pool_the_players_and_the_first_side() {
    when(detector.detect(any()))
        .thenReturn(
            new DetectedText(
                960, 540, List.of(word("Chupapi", 145, 95), word("TERMIT", 825, 179))));
    when(players.findByAccountIds(List.of(7L)))
        .thenReturn(List.of(PlayerDomain.builder().id(7L).name("termit").build()));

    Read read = (Read) reader.read(DrawnIcons.png(draftScreen(0)), List.of(7L));

    assertThat(read.state().pool()).hasSize(48).allMatch(Recognised.class::isInstance);
    assertThat(read.state().firstTurn()).isEqualTo(Side.DIRE);
    List<Player> ten = read.state().players();
    assertThat(ten).hasSize(10);
    assertThat(ten.get(0)).isEqualTo(new Player(Side.DIRE, 0, "Chupapi", null, List.of(), null));
    assertThat(ten.get(6)).isEqualTo(new Player(Side.RADIANT, 1, "TERMIT", 7L, List.of(), null));
    assertThat(ten.get(9)).isEqualTo(new Player(Side.RADIANT, 4, null, null, List.of(), null));
    assertThat(read.names()).containsExactly("Chupapi", "TERMIT");
    verify(detector, times(1)).detect(any());
  }

  @Test
  void does_not_ask_the_database_without_a_focus_group() {
    reader.read(DrawnIcons.png(draftScreen(0)), List.of());

    verifyNoInteractions(players);
  }

  @Test
  void reads_a_screen_with_40_skills() {
    assertThat(reader.read(DrawnIcons.png(draftScreen(8)), List.of())).isInstanceOf(Read.class);
  }

  @Test
  void refuses_a_screen_with_39_skills() {
    assertThat(reader.read(DrawnIcons.png(draftScreen(9)), List.of()))
        .isEqualTo(new TooFewSkills(39));
    verifyNoInteractions(detector);
  }

  @Test
  void refuses_bytes_that_are_no_picture() {
    assertRefused(new byte[] {1, 2, 3}, Refusal.NOT_A_PICTURE);
    assertRefused(new byte[0], Refusal.NOT_A_PICTURE);
  }

  @Test
  void refuses_a_cut_off_picture() {
    byte[] png = DrawnIcons.png(draftScreen(0));

    assertRefused(Arrays.copyOf(png, png.length / 2), Refusal.NOT_A_PICTURE);
  }

  @Test
  void refuses_a_shape_other_than_16_to_9() {
    assertRefused(
        DrawnIcons.png(new BufferedImage(1024, 768, BufferedImage.TYPE_INT_RGB)),
        Refusal.UNSUPPORTED_SHAPE);
  }

  @Test
  void refuses_a_picture_higher_than_an_8k_screen() {
    assertRefused(
        DrawnIcons.png(new BufferedImage(7696, 4329, BufferedImage.TYPE_BYTE_BINARY)),
        Refusal.UNSUPPORTED_SHAPE);
  }

  @Test
  void refuses_a_picture_without_the_turn_strip() {
    BufferedImage screen = draftScreen(0);
    Box tile = layout.firstTurnTile();
    erase(screen, List.of(tile));

    assertRefused(DrawnIcons.png(screen), Refusal.NOT_A_DRAFT_SCREEN);
  }

  @Test
  void refuses_a_picture_without_a_single_skill() {
    BufferedImage screen = draftScreen(0);
    List<Box> cells = new ArrayList<>(layout.ultimates());
    cells.addAll(layout.regulars());
    erase(screen, cells);

    assertRefused(DrawnIcons.png(screen), Refusal.NOT_A_DRAFT_SCREEN);
  }

  @Test
  void refuses_a_picture_without_player_colours() {
    BufferedImage screen = draftScreen(0);
    List<Box> lines = new ArrayList<>();
    for (Column column : Column.values()) {
      for (int row = 0; row < 5; row++) {
        lines.add(layout.heroStatusLine(column, row));
      }
    }
    erase(screen, lines);

    assertRefused(DrawnIcons.png(screen), Refusal.NOT_A_DRAFT_SCREEN);
  }

  @Test
  void tells_a_colourless_column_from_the_other_one() {
    BufferedImage screen = draftScreen(0);
    List<Box> lines = new ArrayList<>();
    for (int row = 0; row < 5; row++) {
      lines.add(layout.heroStatusLine(Column.LEFT, row));
    }
    erase(screen, lines);

    Read read = (Read) reader.read(DrawnIcons.png(screen), List.of());

    assertThat(read.state().players().getFirst().side()).isEqualTo(Side.DIRE);
  }

  private static void erase(BufferedImage screen, List<Box> boxes) {
    Graphics2D graphics = screen.createGraphics();
    graphics.setColor(Color.BLACK);
    boxes.forEach(box -> graphics.fillRect(box.x(), box.y(), box.width(), box.height()));
    graphics.dispose();
  }

  private void assertRefused(byte[] image, Refusal reason) {
    assertThat(reader.read(image, List.of())).isEqualTo(new Refused(reason));
    verifyNoInteractions(detector);
  }
}
