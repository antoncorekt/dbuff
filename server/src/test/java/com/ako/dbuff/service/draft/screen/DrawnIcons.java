package com.ako.dbuff.service.draft.screen;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Random;
import javax.imageio.ImageIO;

/** Icons drawn for the tests: a pattern of coloured squares that is different for every id. */
final class DrawnIcons {
  private static final int SQUARES = 4;

  private DrawnIcons() {}

  static BufferedImage icon(long id) {
    Random random = new Random(id * 7919);
    BufferedImage icon = new BufferedImage(32, 32, BufferedImage.TYPE_INT_RGB);
    Graphics2D graphics = icon.createGraphics();
    int side = icon.getWidth() / SQUARES;
    for (int row = 0; row < SQUARES; row++) {
      for (int column = 0; column < SQUARES; column++) {
        graphics.setColor(new Color(random.nextInt(256), random.nextInt(256), random.nextInt(256)));
        graphics.fillRect(column * side, row * side, side, side);
      }
    }
    graphics.dispose();
    return icon;
  }

  static byte[] png(BufferedImage image) {
    try {
      ByteArrayOutputStream bytes = new ByteArrayOutputStream();
      ImageIO.write(image, "png", bytes);
      return bytes.toByteArray();
    } catch (IOException e) {
      throw new AssertionError(e);
    }
  }
}
