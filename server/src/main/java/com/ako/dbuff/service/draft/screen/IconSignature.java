package com.ako.dbuff.service.draft.screen;

import com.ako.dbuff.service.draft.screen.DraftScreenLayout.Box;
import java.awt.image.BufferedImage;
import java.util.Optional;

/**
 * A small colour picture of the inner part of an icon, with brightness and contrast taken out, so
 * that two signatures of one icon are alike however large or light it was drawn.
 */
public final class IconSignature {
  private static final int GRID = 16;
  private static final int CHANNELS = 3;
  private static final double INNER_PART = 0.8;
  // Colour levels of spread below which a picture has nothing to compare: an empty cell.
  private static final double MIN_SPREAD = 8;

  private final float[] values;

  private IconSignature(float[] values) {
    this.values = values;
  }

  /** Empty when the picture is flat. */
  public static Optional<IconSignature> of(BufferedImage icon) {
    return of(icon, new Box(0, 0, icon.getWidth(), icon.getHeight()));
  }

  /** The signature of the icon drawn in {@code area}; its border is left out. */
  static Optional<IconSignature> of(BufferedImage image, Box area) {
    double width = area.width() * INNER_PART;
    double height = area.height() * INNER_PART;
    double left = area.x() + (area.width() - width) / 2;
    double top = area.y() + (area.height() - height) / 2;
    float[] values = new float[GRID * GRID * CHANNELS];
    for (int row = 0; row < GRID; row++) {
      for (int column = 0; column < GRID; column++) {
        average(
            image,
            left + column * width / GRID,
            top + row * height / GRID,
            width / GRID,
            height / GRID,
            values,
            (row * GRID + column) * CHANNELS);
      }
    }
    return normalised(values);
  }

  /** 1 for the same picture, around 0 for unrelated ones. */
  double similarity(IconSignature other) {
    double sum = 0;
    for (int i = 0; i < values.length; i++) {
      sum += values[i] * other.values[i];
    }
    return sum;
  }

  /** Writes the mean colour of a rectangle, pixels cut by its edge counted by their share. */
  private static void average(
      BufferedImage image,
      double left,
      double top,
      double width,
      double height,
      float[] into,
      int at) {
    double red = 0;
    double green = 0;
    double blue = 0;
    double total = 0;
    for (int y = (int) Math.floor(top); y < top + height; y++) {
      double shareY = Math.min(y + 1, top + height) - Math.max(y, top);
      for (int x = (int) Math.floor(left); x < left + width; x++) {
        double share = shareY * (Math.min(x + 1, left + width) - Math.max(x, left));
        int rgb =
            image.getRGB(
                Math.clamp(x, 0, image.getWidth() - 1), Math.clamp(y, 0, image.getHeight() - 1));
        red += share * ((rgb >> 16) & 0xff);
        green += share * ((rgb >> 8) & 0xff);
        blue += share * (rgb & 0xff);
        total += share;
      }
    }
    into[at] = (float) (red / total);
    into[at + 1] = (float) (green / total);
    into[at + 2] = (float) (blue / total);
  }

  private static Optional<IconSignature> normalised(float[] values) {
    double mean = 0;
    for (float value : values) {
      mean += value;
    }
    mean /= values.length;
    double squares = 0;
    for (float value : values) {
      squares += (value - mean) * (value - mean);
    }
    if (Math.sqrt(squares / values.length) < MIN_SPREAD) {
      return Optional.empty();
    }
    double length = Math.sqrt(squares);
    for (int i = 0; i < values.length; i++) {
      values[i] = (float) ((values[i] - mean) / length);
    }
    return Optional.of(new IconSignature(values));
  }
}
