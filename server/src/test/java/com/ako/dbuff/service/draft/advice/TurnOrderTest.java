package com.ako.dbuff.service.draft.advice;

import com.ako.dbuff.service.draft.DraftState.Side;
import com.ako.dbuff.service.draft.advice.TurnOrder.Seat;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TurnOrderTest {

  @ParameterizedTest
  @CsvSource({
    "1, RADIANT, 0",
    "2, DIRE, 0",
    "10, DIRE, 4",
    "11, DIRE, 4",
    "20, RADIANT, 0",
    "21, RADIANT, 0",
    "50, DIRE, 4"
  })
  void goes_down_the_rows_and_back(int turn, Side side, int row) {
    assertThat(TurnOrder.seat(turn, Side.RADIANT)).isEqualTo(new Seat(side, row));
  }

  @Test
  void begins_with_the_first_side() {
    assertThat(TurnOrder.seat(1, Side.DIRE)).isEqualTo(new Seat(Side.DIRE, 0));
    assertThat(TurnOrder.seat(2, Side.DIRE)).isEqualTo(new Seat(Side.RADIANT, 0));
  }

  @Test
  void knows_no_turn_outside_the_draft() {
    assertThatThrownBy(() -> TurnOrder.seat(0, Side.RADIANT))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> TurnOrder.seat(51, Side.RADIANT))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void finds_the_next_turn_of_the_same_player() {
    assertThat(TurnOrder.nextTurn(1, Side.RADIANT)).isEqualTo(OptionalInt.of(20));
    assertThat(TurnOrder.nextTurn(10, Side.RADIANT)).isEqualTo(OptionalInt.of(11));
    assertThat(TurnOrder.nextTurn(41, Side.RADIANT)).isEmpty();
  }
}
