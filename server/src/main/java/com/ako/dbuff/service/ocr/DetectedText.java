package com.ako.dbuff.service.ocr;

import java.util.List;

/**
 * The words found in an image.
 *
 * <p>Width and height are those of the image that was actually read, which is smaller than the
 * original when it had to be scaled down. All coordinates refer to it. Both are zero when the
 * detector reports no page.
 */
public record DetectedText(int width, int height, List<Word> words) {

  public record Word(String text, Box box) {}

  /** The outline of a word. It has at least one corner and may be slightly rotated. */
  public record Box(List<Point> corners) {

    public int centerX() {
      return corners.stream().mapToInt(Point::x).sum() / corners.size();
    }

    public int centerY() {
      return corners.stream().mapToInt(Point::y).sum() / corners.size();
    }

    public int right() {
      return corners.stream().mapToInt(Point::x).max().orElseThrow();
    }
  }

  public record Point(int x, int y) {}
}
