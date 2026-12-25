package com.ako.dbuff.service.draft.screen;

import com.ako.dbuff.service.draft.DraftState.Side;
import com.ako.dbuff.service.draft.screen.DraftScreenLayout.Box;
import com.ako.dbuff.service.draft.screen.DraftScreenLayout.Column;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FirstSideReaderTest {
  private static final Color RED = new Color(171, 0, 0);
  private static final Color GREEN = new Color(0, 100, 0);

  private final DraftScreenLayout layout = DraftScreenLayout.forSize(1920, 1080).orElseThrow();
  private final BufferedImage screen = new BufferedImage(1920, 1080, BufferedImage.TYPE_INT_RGB);

  private void tile(Color border, Color avatar) {
    Box box = layout.firstTurnTile();
    Graphics2D graphics = screen.createGraphics();
    graphics.setColor(border);
    graphics.drawRect(box.x() + 4, box.y() + 4, box.width() - 9, box.height() - 9);
    graphics.setColor(avatar);
    graphics.fillRect(box.x() + 10, box.y() + 10, box.width() - 20, box.height() - 20);
    graphics.dispose();
  }

  @Test
  void a_red_border_is_dire() {
    tile(RED, Color.GREEN);

    assertThat(FirstSideReader.read(screen, layout)).contains(Side.DIRE);
  }

  @Test
  void a_green_border_is_radiant() {
    tile(GREEN, Color.RED);

    assertThat(FirstSideReader.read(screen, layout)).contains(Side.RADIANT);
  }

  @Test
  void another_colour_tells_nothing() {
    tile(Color.GRAY, Color.RED);

    assertThat(FirstSideReader.read(screen, layout)).isEmpty();
  }

  @Test
  void a_column_shows_the_colour_of_its_lines() {
    Graphics2D graphics = screen.createGraphics();
    Box line = layout.heroStatusLine(Column.RIGHT, 3);
    graphics.setColor(new Color(90, 220, 90));
    graphics.fillRect(line.x() + 100, line.y() + 5, 100, 12);
    graphics.dispose();

    assertThat(FirstSideReader.ofColumn(screen, layout, Column.RIGHT)).contains(Side.RADIANT);
    assertThat(FirstSideReader.ofColumn(screen, layout, Column.LEFT)).isEmpty();
  }
}
