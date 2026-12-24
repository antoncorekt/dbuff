package com.ako.dbuff.service.draft.screen;

import com.ako.dbuff.service.draft.screen.DraftScreenLayout.Box;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Finds which icon is drawn in a cell, allowing for a cell that is a little off or resized. */
public final class IconMatcher {
  static final double MIN_SCORE = 0.60;
  static final double MIN_GAP = 0.03;

  private static final double[] SCALES = {0.88, 0.94, 1.0, 1.06, 1.12};
  // Shifts as shares of the cell side.
  private static final double[] SHIFTS = {-0.08, -0.04, 0, 0.04, 0.08};

  /** The best skill for a cell; {@code gap} is how far it leads the next one. */
  public record Match(long skillId, double score, double gap) {
    public boolean isCertain() {
      return score >= MIN_SCORE && gap >= MIN_GAP;
    }
  }

  private IconMatcher() {}

  /** Empty for a cell with nothing drawn in it, and when there are no icons. */
  public static Optional<Match> best(
      BufferedImage screenshot, Box cell, Map<Long, IconSignature> icons) {
    List<IconSignature> views = views(screenshot, cell);
    if (views.isEmpty() || icons.isEmpty()) {
      return Optional.empty();
    }
    long bestId = 0;
    double best = -Double.MAX_VALUE;
    double second = -1;
    for (Map.Entry<Long, IconSignature> icon : icons.entrySet()) {
      double score = -1;
      for (IconSignature view : views) {
        score = Math.max(score, view.similarity(icon.getValue()));
      }
      if (score > best) {
        second = Math.max(second, best);
        best = score;
        bestId = icon.getKey();
      } else {
        second = Math.max(second, score);
      }
    }
    return Optional.of(new Match(bestId, best, best - second));
  }

  private static List<IconSignature> views(BufferedImage screenshot, Box cell) {
    List<IconSignature> views = new ArrayList<>();
    for (double scale : SCALES) {
      int width = (int) Math.round(cell.width() * scale);
      int height = (int) Math.round(cell.height() * scale);
      for (double shiftY : SHIFTS) {
        for (double shiftX : SHIFTS) {
          int x = (int) Math.round(cell.x() + (cell.width() - width) / 2.0 + shiftX * cell.width());
          int y =
              (int) Math.round(cell.y() + (cell.height() - height) / 2.0 + shiftY * cell.height());
          IconSignature.of(screenshot, new Box(x, y, width, height)).ifPresent(views::add);
        }
      }
    }
    return views;
  }
}
