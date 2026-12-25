package com.ako.dbuff.service.draft.screen;

import com.ako.dbuff.service.draft.screen.DraftScreenLayout.Box;
import com.ako.dbuff.service.draft.screen.DraftScreenLayout.Column;
import com.ako.dbuff.service.ocr.DetectedText;
import java.util.Comparator;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Takes the name of a player from the words that lie in the name line of the player's place. */
final class PlayerNameReader {
  private static final Pattern CLAN_TAG = Pattern.compile("\\[[^\\]]*\\]");
  // The closing bracket may be unread; the name can follow, so only the next word goes.
  private static final Pattern UNCLOSED_TAG = Pattern.compile("\\[\\s*\\S*");
  private static final Pattern STRAY_BRACKET = Pattern.compile("\\]");
  // Single marks read off the avatar beside the name.
  private static final Pattern EDGE_MARKS =
      Pattern.compile("^(?:[^\\p{L}\\p{N}\\s]\\s+)+|(?:\\s+[^\\p{L}\\p{N}\\s])+$");
  private static final Pattern SPACES = Pattern.compile("\\s+");
  private static final Pattern LETTER_OR_DIGIT = Pattern.compile("[\\p{L}\\p{N}]");

  private PlayerNameReader() {}

  /**
   * The name at a player's place, empty when nothing readable is there. The words are in the
   * detector's picture, the layout in the original one of the given size.
   */
  static Optional<String> read(
      DetectedText text, DraftScreenLayout layout, int width, int height, Column column, int row) {
    Box line = layout.nameLine(column, row);
    // The detector reports no size when it found no page; the coordinates are then taken as given.
    double scaleX = text.width() > 0 ? (double) width / text.width() : 1;
    double scaleY = text.height() > 0 ? (double) height / text.height() : 1;
    String joined =
        text.words().stream()
            .filter(word -> isIn(line, word.box(), scaleX, scaleY))
            .sorted(Comparator.comparingInt(word -> word.box().centerX()))
            .map(DetectedText.Word::text)
            .collect(Collectors.joining(" "));
    return clean(joined);
  }

  private static boolean isIn(Box line, DetectedText.Box word, double scaleX, double scaleY) {
    double x = word.centerX() * scaleX;
    double y = word.centerY() * scaleY;
    return x >= line.x()
        && x < line.x() + line.width()
        && y >= line.y()
        && y < line.y() + line.height();
  }

  /** The name without clan tags and stray marks, empty when nothing readable is left. */
  static Optional<String> clean(String raw) {
    String name = CLAN_TAG.matcher(raw).replaceAll(" ");
    name = UNCLOSED_TAG.matcher(name).replaceAll(" ");
    name = STRAY_BRACKET.matcher(name).replaceAll(" ");
    name = SPACES.matcher(name).replaceAll(" ").strip();
    name = EDGE_MARKS.matcher(name).replaceAll("");
    return LETTER_OR_DIGIT.matcher(name).find() ? Optional.of(name) : Optional.empty();
  }
}
