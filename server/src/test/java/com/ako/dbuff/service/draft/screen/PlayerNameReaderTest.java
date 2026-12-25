package com.ako.dbuff.service.draft.screen;

import com.ako.dbuff.service.draft.screen.DraftScreenLayout.Column;
import com.ako.dbuff.service.ocr.DetectedText;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PlayerNameReaderTest {
  private final DraftScreenLayout layout = DraftScreenLayout.forSize(1920, 1080).orElseThrow();

  private static DetectedText.Word word(String text, int x, int y) {
    return new DetectedText.Word(text, new DetectedText.Box(List.of(new DetectedText.Point(x, y))));
  }

  private Optional<String> read(Column column, int row, DetectedText.Word... words) {
    return PlayerNameReader.read(
        new DetectedText(1920, 1080, List.of(words)), layout, 1920, 1080, column, row);
  }

  @Test
  void joins_the_words_of_the_line_from_left_to_right() {
    assertThat(read(Column.RIGHT, 0, word("пастухов", 1610, 190), word("Лолец", 1540, 190)))
        .contains("Лолец пастухов");
  }

  @Test
  void takes_only_the_line_of_the_asked_place() {
    DetectedText.Word[] words = {
      word("ГЕРОЯ", 270, 163),
      word("Chupapi", 290, 190),
      word("TiT", 270, 358),
      word("TERMIT", 1650, 190),
      word("чат", 700, 190)
    };

    assertThat(read(Column.LEFT, 0, words)).contains("Chupapi");
    assertThat(read(Column.LEFT, 1, words)).contains("TiT");
    assertThat(read(Column.RIGHT, 0, words)).contains("TERMIT");
    assertThat(read(Column.LEFT, 2, words)).isEmpty();
  }

  @Test
  void drops_a_clan_tag_in_brackets_drawn_above_the_line() {
    assertThat(
            read(
                Column.LEFT,
                0,
                word("Professor", 300, 190),
                word("[", 340, 184),
                word("GD2L", 355, 184),
                word("]", 372, 184)))
        .contains("Professor");
  }

  @Test
  void drops_a_tag_with_an_unread_bracket() {
    assertThat(read(Column.LEFT, 0, word("Greedy", 290, 190), word("[фурря", 350, 186)))
        .contains("Greedy");
    assertThat(read(Column.LEFT, 0, word("Greedy", 290, 190), word("]", 370, 186)))
        .contains("Greedy");
  }

  @Test
  void keeps_the_name_after_a_tag_with_an_unread_closing_bracket() {
    assertThat(read(Column.LEFT, 0, word("[GD2L", 300, 184), word("Professor", 370, 190)))
        .contains("Professor");
    assertThat(
            read(
                Column.LEFT,
                0,
                word("[", 290, 184),
                word("GD2L", 305, 184),
                word("Professor", 370, 190)))
        .contains("Professor");
  }

  @Test
  void drops_single_marks_beside_the_name() {
    assertThat(
            read(
                Column.LEFT,
                0,
                word("•", 235, 190),
                word("mr.Sidr", 290, 190),
                word("'", 350, 190)))
        .contains("mr.Sidr");
  }

  @Test
  void a_line_without_letters_or_digits_is_an_empty_name() {
    assertThat(read(Column.LEFT, 4, word("///", 262, 862))).isEmpty();
  }

  @Test
  void scales_the_words_from_the_picture_the_detector_saw() {
    DetectedText half = new DetectedText(960, 540, List.of(word("TiT", 134, 179)));

    assertThat(PlayerNameReader.read(half, layout, 1920, 1080, Column.LEFT, 1)).contains("TiT");
  }

  @Test
  void takes_the_coordinates_as_given_without_a_page_size() {
    DetectedText unsized = new DetectedText(0, 0, List.of(word("TiT", 270, 358)));

    assertThat(PlayerNameReader.read(unsized, layout, 1920, 1080, Column.LEFT, 1)).contains("TiT");
  }
}
