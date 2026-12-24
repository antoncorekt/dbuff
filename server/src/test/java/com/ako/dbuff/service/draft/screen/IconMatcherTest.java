package com.ako.dbuff.service.draft.screen;

import com.ako.dbuff.service.draft.screen.DraftScreenLayout.Box;
import com.ako.dbuff.service.draft.screen.IconMatcher.Match;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class IconMatcherTest {
  private static final Box CELL = new Box(70, 70, 60, 60);

  private final Map<Long, IconSignature> library = library(1, 2, 3, 4);

  @Test
  void finds_an_icon_drawn_in_its_cell() {
    Match match = read(screen(drawn(2), CELL.x(), CELL.y(), CELL.width())).orElseThrow();

    assertThat(match.skillId()).isEqualTo(2);
    assertThat(match.isCertain()).isTrue();
  }

  @Test
  void finds_a_shifted_icon() {
    Match match = read(screen(drawn(3), CELL.x() + 4, CELL.y() - 4, CELL.width())).orElseThrow();

    assertThat(match.skillId()).isEqualTo(3);
    assertThat(match.isCertain()).isTrue();
  }

  @Test
  void finds_a_darker_icon() {
    BufferedImage darker = drawn(1);
    for (int y = 0; y < darker.getHeight(); y++) {
      for (int x = 0; x < darker.getWidth(); x++) {
        Color color = new Color(darker.getRGB(x, y));
        darker.setRGB(x, y, color.darker().getRGB());
      }
    }

    Match match = read(screen(darker, CELL.x(), CELL.y(), CELL.width())).orElseThrow();

    assertThat(match.skillId()).isEqualTo(1);
    assertThat(match.isCertain()).isTrue();
  }

  @Test
  void finds_a_resized_icon() {
    Match match = read(screen(drawn(4), CELL.x() + 3, CELL.y() + 3, 54)).orElseThrow();

    assertThat(match.skillId()).isEqualTo(4);
    assertThat(match.isCertain()).isTrue();
  }

  @Test
  void is_not_certain_between_two_similar_icons() {
    BufferedImage twin = drawn(1);
    Graphics2D graphics = twin.createGraphics();
    graphics.setColor(Color.WHITE);
    graphics.fillRect(60, 60, 4, 4);
    graphics.dispose();
    Map<Long, IconSignature> similar = new LinkedHashMap<>(library);
    similar.put(5L, IconSignature.of(twin).orElseThrow());

    Match match =
        IconMatcher.best(screen(drawn(1), CELL.x(), CELL.y(), CELL.width()), CELL, similar)
            .orElseThrow();

    assertThat(match.gap()).isLessThan(IconMatcher.MIN_GAP);
    assertThat(match.isCertain()).isFalse();
  }

  @Test
  void does_not_recognise_a_blank_cell() {
    BufferedImage empty = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);

    assertThat(read(empty)).isEmpty();
  }

  @Test
  void is_not_certain_about_an_icon_it_does_not_have() {
    Match match = read(screen(drawn(9), CELL.x(), CELL.y(), CELL.width())).orElseThrow();

    assertThat(match.isCertain()).isFalse();
  }

  private Optional<Match> read(BufferedImage screen) {
    return IconMatcher.best(screen, CELL, library);
  }

  private static Map<Long, IconSignature> library(long... ids) {
    Map<Long, IconSignature> icons = new LinkedHashMap<>();
    for (long id : ids) {
      icons.put(id, IconSignature.of(drawn(id)).orElseThrow());
    }
    return icons;
  }

  /** A made-up 64 px icon: a grid of colours that the number decides. */
  private static BufferedImage drawn(long seed) {
    Random random = new Random(seed);
    BufferedImage icon = new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB);
    Graphics2D graphics = icon.createGraphics();
    for (int y = 0; y < 4; y++) {
      for (int x = 0; x < 4; x++) {
        graphics.setColor(new Color(random.nextInt(0x1000000)));
        graphics.fillRect(x * 16, y * 16, 16, 16);
      }
    }
    graphics.dispose();
    return icon;
  }

  private static BufferedImage screen(BufferedImage icon, int x, int y, int size) {
    BufferedImage screen = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
    Graphics2D graphics = screen.createGraphics();
    graphics.setRenderingHint(
        RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    graphics.drawImage(icon, x, y, size, size, null);
    graphics.dispose();
    return screen;
  }
}
