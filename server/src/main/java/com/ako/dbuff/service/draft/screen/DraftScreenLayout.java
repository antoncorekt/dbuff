package com.ako.dbuff.service.draft.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Where the parts of an Ability Draft screen are. The values are measured on a 1920x1080 screenshot
 * and scale with the height, so only 16:9 pictures are understood.
 */
public final class DraftScreenLayout {
  private static final double BASE_HEIGHT = 1080;
  private static final double ASPECT = 16.0 / 9.0;
  private static final double ASPECT_TOLERANCE = 0.01;

  /** Cells in a row of the board; the left half and the right half are apart. */
  public static final int CELLS_PER_ROW = 6;

  private static final int ULTIMATE_SIZE = 60;
  private static final int[] ULTIMATE_ROW_Y = {195, 291};
  private static final int[][] ULTIMATE_X = {
    {721, 817, 912, 1009, 1105, 1202},
    {726, 819, 913, 1008, 1102, 1195}
  };

  // The board is drawn in perspective: the icons grow from the top row to the bottom one.
  private static final int[] REGULAR_ROW_Y = {366, 433, 502, 619, 700, 787};
  private static final int[] REGULAR_ROW_SIZE = {52, 52, 54, 58, 60, 62};
  private static final int[][] REGULAR_X = {
    {755, 831, 909, 1012, 1090, 1167},
    {748, 829, 908, 1013, 1094, 1173},
    {743, 825, 907, 1015, 1097, 1179},
    {733, 818, 904, 1018, 1103, 1189},
    {725, 814, 902, 1020, 1108, 1197},
    {720, 809, 901, 1021, 1111, 1203}
  };

  static final int PLAYER_ROWS = 5;
  private static final int PLAYER_ROW_PITCH = 168;
  private static final int SLOT_SIZE = 54;
  private static final int SLOT_Y = 264;
  private static final int[] LEFT_SLOT_X = {246, 306, 366, 426};
  private static final int[] RIGHT_SLOT_X = {1494, 1554, 1614, 1674};
  private static final int STATUS_LINE_Y = 163;
  private static final int NAME_LINE_Y = 190;
  private static final int LINE_HEIGHT = 26;
  private static final int LINE_WIDTH = 250;
  private static final int LEFT_TEXT_X = 220;
  private static final int RIGHT_TEXT_X = 1450;

  private static final int TURN_TILE_X = 243;
  private static final int TURN_TILE_Y = 51;
  private static final int TURN_TILE_SIZE = 62;

  /** A rectangle in pixels of the screenshot. */
  public record Box(int x, int y, int width, int height) {}

  /** The two player columns. Which team a column shows is told by its colour, not its place. */
  public enum Column {
    LEFT,
    RIGHT
  }

  private final double scale;

  private DraftScreenLayout(double scale) {
    this.scale = scale;
  }

  /** Empty when the screen shape is not supported. */
  public static Optional<DraftScreenLayout> forSize(int width, int height) {
    if (width <= 0 || height <= 0) {
      return Optional.empty();
    }
    if (Math.abs((double) width / height / ASPECT - 1) > ASPECT_TOLERANCE) {
      return Optional.empty();
    }
    return Optional.of(new DraftScreenLayout(height / BASE_HEIGHT));
  }

  /** The 12 ultimate cells, row by row. */
  public List<Box> ultimates() {
    List<Box> cells = new ArrayList<>();
    for (int row = 0; row < ULTIMATE_ROW_Y.length; row++) {
      for (int x : ULTIMATE_X[row]) {
        cells.add(centred(x, ULTIMATE_ROW_Y[row], ULTIMATE_SIZE));
      }
    }
    return cells;
  }

  /** The 36 regular cells, row by row; each half row is the three skills of one hero. */
  public List<Box> regulars() {
    List<Box> cells = new ArrayList<>();
    for (int row = 0; row < REGULAR_ROW_Y.length; row++) {
      for (int x : REGULAR_X[row]) {
        cells.add(centred(x, REGULAR_ROW_Y[row], REGULAR_ROW_SIZE[row]));
      }
    }
    return cells;
  }

  /** One of the four held skill slots of a player, {@code slot} counted from the left. */
  public Box skillSlot(Column column, int row, int slot) {
    Objects.checkIndex(row, PLAYER_ROWS);
    int[] xs =
        switch (column) {
          case LEFT -> LEFT_SLOT_X;
          case RIGHT -> RIGHT_SLOT_X;
        };
    return centred(xs[slot], SLOT_Y + row * PLAYER_ROW_PITCH, SLOT_SIZE);
  }

  /** The line above the name that says whether the player has a hero. */
  public Box heroStatusLine(Column column, int row) {
    return textLine(column, row, STATUS_LINE_Y);
  }

  public Box nameLine(Column column, int row) {
    return textLine(column, row, NAME_LINE_Y);
  }

  /** The first tile of the turn strip; its border has the colour of the side that begins. */
  public Box firstTurnTile() {
    return centred(TURN_TILE_X, TURN_TILE_Y, TURN_TILE_SIZE);
  }

  private Box textLine(Column column, int row, int centreY) {
    Objects.checkIndex(row, PLAYER_ROWS);
    int left =
        switch (column) {
          case LEFT -> LEFT_TEXT_X;
          case RIGHT -> RIGHT_TEXT_X;
        };
    int top = centreY + row * PLAYER_ROW_PITCH - LINE_HEIGHT / 2;
    return new Box(scaled(left), scaled(top), scaled(LINE_WIDTH), scaled(LINE_HEIGHT));
  }

  private Box centred(int centreX, int centreY, int size) {
    int side = scaled(size);
    return new Box(scaled(centreX) - side / 2, scaled(centreY) - side / 2, side, side);
  }

  private int scaled(int value) {
    return (int) Math.round(value * scale);
  }
}
