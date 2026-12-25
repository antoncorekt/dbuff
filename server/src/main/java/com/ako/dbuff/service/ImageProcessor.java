package com.ako.dbuff.service;

import com.ako.dbuff.service.ocr.DetectedText;
import com.ako.dbuff.service.ocr.TextDetector;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Extracts player names from an uploaded image, using the words found by a {@link TextDetector}.
 */
@Slf4j
@Service
public class ImageProcessor {

  /** Expected number of player names on a Dota 2 scoreboard (5 Radiant + 5 Dire). */
  private static final int EXPECTED_PLAYER_COUNT = 10;

  /**
   * Labels shown above an unpicked Ability Draft slot ("ГЕРОЯ НЕТ" in Russian, "NO HERO" in
   * English), normalized (uppercased, non-alphanumeric stripped). Each such label sits directly
   * above that slot's player name, so it anchors name extraction.
   */
  private static final Set<String> HERO_SLOT_LABELS = Set.of("ГЕРОЯНЕТ", "NOHERO");

  /** Max vertical distance (px) between word centers considered part of the same text line. */
  private static final int LINE_Y_TOLERANCE = 12;

  /** Max vertical gap (px) between a slot label and the player name directly beneath it. */
  private static final int MAX_NAME_GAP_BELOW_LABEL = 60;

  /** Emitted for a slot whose label is detected but whose name OCR cannot read (e.g. "///"). */
  private static final String UNKNOWN_PLAYER = "UNKNOWN";

  private final TextDetector textDetector;

  public ImageProcessor(TextDetector textDetector) {
    this.textDetector = textDetector;
  }

  /**
   * Detects text in the given image and extracts up to {@value #EXPECTED_PLAYER_COUNT} player-name
   * candidates.
   *
   * @param imageBytes the raw image bytes (PNG, JPEG, etc.)
   * @return the list of extracted player names (may be fewer than expected if OCR is incomplete)
   * @throws IllegalStateException if text detection is unavailable or reports an error
   */
  public List<String> extractPlayerNames(byte[] imageBytes) {
    List<String> names = parsePlayerNames(textDetector.detect(imageBytes));
    log.info("Extracted {} player names", names.size());
    return names;
  }

  /**
   * Extracts player names from the detected words using the Ability Draft layout.
   *
   * <p>The flat full text interleaves both player columns with unrelated centre-screen UI text
   * (draft board, chat, timers), so it cannot be split by lines. Instead this uses each word's
   * bounding box: names live in two vertical columns (far left and far right), and every player
   * name sits directly beneath a "ГЕРОЯ НЕТ" / "NO HERO" slot label. We therefore group words into
   * lines per column and, for each slot-label line, take the line immediately below it as the name.
   *
   * <p>NOTE: this is tuned to the Dota 2 Ability Draft pre-pick screen (where every slot shows the
   * "no hero" label). If a client language other than Russian/English is used, add its label to
   * {@link #HERO_SLOT_LABELS}. Names rendered as pure symbols (e.g. "///") may not be detected by
   * OCR; such slots are emitted as {@value #UNKNOWN_PLAYER} so the result still maps 1:1 to the ten
   * on-screen slots.
   *
   * @param text the detected words with their boxes
   * @return up to {@value #EXPECTED_PLAYER_COUNT} player names, left column first then right
   */
  private List<String> parsePlayerNames(DetectedText text) {
    List<Word> words = new ArrayList<>();
    int maxX = 0;
    for (DetectedText.Word word : text.words()) {
      words.add(new Word(word.text(), word.box().centerX(), word.box().centerY()));
      maxX = Math.max(maxX, word.box().right());
    }
    if (words.isEmpty()) {
      return List.of();
    }

    // Vertical midline separates the two player columns.
    int midX = text.width() > 0 ? text.width() / 2 : maxX / 2;

    List<String> names = new ArrayList<>(extractColumnNames(words, midX, true));
    names.addAll(extractColumnNames(words, midX, false));

    return names.size() > EXPECTED_PLAYER_COUNT ? names.subList(0, EXPECTED_PLAYER_COUNT) : names;
  }

  /**
   * Extracts the player names from a single column (left or right of {@code midX}).
   *
   * @param allWords all detected words
   * @param midX the vertical midline separating the two columns
   * @param leftColumn {@code true} for the left column, {@code false} for the right
   * @return the player names in that column, top to bottom
   */
  private List<String> extractColumnNames(List<Word> allWords, int midX, boolean leftColumn) {
    List<Word> column = new ArrayList<>();
    for (Word word : allWords) {
      if ((word.centerX < midX) == leftColumn) {
        column.add(word);
      }
    }
    column.sort(Comparator.comparingInt(word -> word.centerY));

    // Group words into text lines: consecutive words within a small y-band form one line.
    List<List<Word>> lines = new ArrayList<>();
    for (Word word : column) {
      List<Word> current = lines.isEmpty() ? null : lines.get(lines.size() - 1);
      if (current != null && Math.abs(lineCenterY(current) - word.centerY) <= LINE_Y_TOLERANCE) {
        current.add(word);
      } else {
        List<Word> line = new ArrayList<>();
        line.add(word);
        lines.add(line);
      }
    }

    // Each slot label is immediately followed by that slot's player name. We emit one entry per
    // detected label, falling back to UNKNOWN_PLAYER when the name is unreadable (e.g. "///") so
    // the result still maps 1:1 to the on-screen slots.
    List<String> names = new ArrayList<>();
    for (int i = 0; i < lines.size(); i++) {
      if (!isHeroSlotLabel(lines.get(i))) {
        continue;
      }
      String name = "";
      if (i + 1 < lines.size()) {
        List<Word> nameLine = lines.get(i + 1);
        boolean withinGap =
            lineCenterY(nameLine) - lineCenterY(lines.get(i)) <= MAX_NAME_GAP_BELOW_LABEL;
        if (withinGap && !isHeroSlotLabel(nameLine)) {
          name = cleanName(joinLine(nameLine));
        }
      }
      names.add(name.isBlank() ? UNKNOWN_PLAYER : name);
    }
    return names;
  }

  private static int lineCenterY(List<Word> line) {
    int sum = 0;
    for (Word word : line) {
      sum += word.centerY;
    }
    return sum / line.size();
  }

  private static String joinLine(List<Word> line) {
    return line.stream()
        .sorted(Comparator.comparingInt(word -> word.centerX))
        .map(word -> word.text)
        .collect(Collectors.joining(" "));
  }

  private static boolean isHeroSlotLabel(List<Word> line) {
    return HERO_SLOT_LABELS.contains(normalize(joinLine(line)));
  }

  private static String normalize(String value) {
    return value.toUpperCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
  }

  /**
   * Strips the surrounding UI noise from a raw name line: clan tags in brackets ({@code [TAG]}), a
   * leading draft-order number ({@code "4."}), and stray standalone glyphs ({@code ? • ' "}).
   *
   * @param raw the joined text of the name line
   * @return the cleaned player name
   */
  private static String cleanName(String raw) {
    String name = raw;
    name = name.replaceAll("\\[[^\\]]*\\]", " "); // clan tag, e.g. [Лоль]
    name = name.replaceAll("[\\[\\]]", " "); // stray unmatched brackets
    name = name.replaceAll("^\\s*\\d+\\.\\s*", ""); // leading draft-order number, e.g. "4."
    name = name.replaceAll("(?<=^|\\s)[?•'\"]+(?=$|\\s)", " "); // stray standalone glyphs
    return name.replaceAll("\\s+", " ").trim();
  }

  /** A detected word and the centre point of its bounding box. */
  private static final class Word {
    private final String text;
    private final int centerX;
    private final int centerY;

    private Word(String text, int centerX, int centerY) {
      this.text = text;
      this.centerX = centerX;
      this.centerY = centerY;
    }
  }
}
