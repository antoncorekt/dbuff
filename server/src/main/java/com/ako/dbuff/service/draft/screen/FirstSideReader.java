package com.ako.dbuff.service.draft.screen;

import com.ako.dbuff.service.draft.DraftState.Side;
import com.ako.dbuff.service.draft.screen.DraftScreenLayout.Box;
import com.ako.dbuff.service.draft.screen.DraftScreenLayout.Column;
import java.awt.image.BufferedImage;
import java.util.Optional;
import java.util.stream.IntStream;

/**
 * Tells a side from the colour the screen draws it in, green for Radiant and red for Dire: the
 * border of a tile of the turn strip, or the lines above the names of a player column.
 */
final class FirstSideReader {
  private static final int STRONG = 50;
  private static final int LEAD = 2;
  // The avatar inside a tile has colours of its own, so only the edge of the box is looked at.
  private static final double BORDER_PART = 0.15;
  private static final int PLAYER_ROWS = 5;

  private FirstSideReader() {}

  /** The side of the first turn; empty when the first tile is neither red nor green. */
  static Optional<Side> read(BufferedImage screenshot, DraftScreenLayout layout) {
    Box tile = layout.firstTurnTile();
    int border = (int) Math.round(tile.width() * BORDER_PART);
    Box avatar =
        new Box(
            tile.x() + border,
            tile.y() + border,
            tile.width() - 2 * border,
            tile.height() - 2 * border);
    Tally tally = count(screenshot, tile, avatar);
    // Half a side of the tile drawn in one colour is enough.
    return tally.side(tile.width() / 2);
  }

  /** The side a player column shows; empty when its lines are neither red nor green. */
  static Optional<Side> ofColumn(
      BufferedImage screenshot, DraftScreenLayout layout, Column column) {
    Tally tally =
        IntStream.range(0, PLAYER_ROWS)
            .mapToObj(row -> count(screenshot, layout.heroStatusLine(column, row), null))
            .reduce(new Tally(0, 0), Tally::plus);
    return tally.side(layout.heroStatusLine(column, 0).height());
  }

  private record Tally(int red, int green) {
    Tally plus(Tally other) {
      return new Tally(red + other.red, green + other.green);
    }

    Optional<Side> side(int enough) {
      if (red >= enough && red > LEAD * green) {
        return Optional.of(Side.DIRE);
      }
      if (green >= enough && green > LEAD * red) {
        return Optional.of(Side.RADIANT);
      }
      return Optional.empty();
    }
  }

  private static Tally count(BufferedImage image, Box area, Box leftOut) {
    int red = 0;
    int green = 0;
    for (int y = Math.max(0, area.y());
        y < Math.min(image.getHeight(), area.y() + area.height());
        y++) {
      for (int x = Math.max(0, area.x());
          x < Math.min(image.getWidth(), area.x() + area.width());
          x++) {
        if (leftOut != null && contains(leftOut, x, y)) {
          continue;
        }
        int rgb = image.getRGB(x, y);
        int r = (rgb >> 16) & 0xff;
        int g = (rgb >> 8) & 0xff;
        int b = rgb & 0xff;
        if (r >= STRONG && r > LEAD * g && r > LEAD * b) {
          red++;
        } else if (g >= STRONG && g > LEAD * r && g > b) {
          green++;
        }
      }
    }
    return new Tally(red, green);
  }

  private static boolean contains(Box box, int x, int y) {
    return x >= box.x() && x < box.x() + box.width() && y >= box.y() && y < box.y() + box.height();
  }
}
