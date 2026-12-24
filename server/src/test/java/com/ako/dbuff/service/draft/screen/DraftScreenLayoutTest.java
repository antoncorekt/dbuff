package com.ako.dbuff.service.draft.screen;

import com.ako.dbuff.service.draft.screen.DraftScreenLayout.Box;
import com.ako.dbuff.service.draft.screen.DraftScreenLayout.Column;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DraftScreenLayoutTest {

  @Test
  void gives_the_measured_rectangles_at_1080p() {
    DraftScreenLayout layout = DraftScreenLayout.forSize(1920, 1080).orElseThrow();

    assertThat(layout.ultimates()).hasSize(12);
    assertThat(layout.ultimates().getFirst()).isEqualTo(new Box(691, 165, 60, 60));
    assertThat(layout.regulars()).hasSize(36);
    assertThat(layout.regulars().getFirst()).isEqualTo(new Box(729, 340, 52, 52));
    assertThat(layout.regulars().getLast()).isEqualTo(new Box(1172, 756, 62, 62));
    assertThat(layout.skillSlot(Column.LEFT, 0, 0)).isEqualTo(new Box(219, 237, 54, 54));
    assertThat(layout.skillSlot(Column.RIGHT, 4, 3)).isEqualTo(new Box(1647, 909, 54, 54));
    assertThat(layout.heroStatusLine(Column.LEFT, 0)).isEqualTo(new Box(220, 150, 250, 26));
    assertThat(layout.nameLine(Column.RIGHT, 1)).isEqualTo(new Box(1450, 345, 250, 26));
    assertThat(layout.firstTurnTile()).isEqualTo(new Box(212, 20, 62, 62));
  }

  @Test
  void scales_with_the_height_at_1440p() {
    DraftScreenLayout layout = DraftScreenLayout.forSize(2560, 1440).orElseThrow();

    assertThat(layout.ultimates().getFirst()).isEqualTo(new Box(921, 220, 80, 80));
    assertThat(layout.firstTurnTile()).isEqualTo(new Box(283, 27, 83, 83));
  }

  @Test
  void refuses_a_shape_that_is_not_16_by_9() {
    assertThat(DraftScreenLayout.forSize(1440, 1080)).isEmpty();
    assertThat(DraftScreenLayout.forSize(1920, 1200)).isEmpty();
    assertThat(DraftScreenLayout.forSize(0, 0)).isEmpty();
  }

  @Test
  void allows_one_percent_of_difference() {
    assertThat(DraftScreenLayout.forSize(1935, 1080)).isPresent();
    assertThat(DraftScreenLayout.forSize(1945, 1080)).isEmpty();
  }
}
