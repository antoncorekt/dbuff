package com.ako.dbuff.service.draft.advice;

import com.ako.dbuff.service.draft.DraftState.Side;
import java.util.OptionalInt;

/**
 * The snake of an Ability Draft: five rounds of ten turns, every second one reversed. In a round
 * the sides alternate, beginning with the first side, and each side goes from its top row down.
 * Turns and rows are counted from 1 and 0.
 */
public final class TurnOrder {
  private static final int SIDES = Side.values().length;
  private static final int SEATS = 10;
  private static final int ROUNDS = 5;
  public static final int TURNS = SEATS * ROUNDS;

  /** A player's place: the side's column and the row in it. */
  public record Seat(Side side, int row) {}

  private TurnOrder() {}

  public static Seat seat(int turn, Side firstTurn) {
    if (turn < 1 || turn > TURNS) {
      throw new IllegalArgumentException("No turn " + turn + " in " + TURNS);
    }
    int round = (turn - 1) / SEATS;
    int position = (turn - 1) % SEATS;
    int index = round % 2 == 0 ? position : SEATS - 1 - position;
    Side side = index % SIDES == 0 ? firstTurn : other(firstTurn);
    return new Seat(side, index / SIDES);
  }

  /** The next turn of the player who has this one; empty after his last. */
  public static OptionalInt nextTurn(int turn, Side firstTurn) {
    Seat seat = seat(turn, firstTurn);
    for (int next = turn + 1; next <= TURNS; next++) {
      if (seat(next, firstTurn).equals(seat)) {
        return OptionalInt.of(next);
      }
    }
    return OptionalInt.empty();
  }

  private static Side other(Side side) {
    return switch (side) {
      case RADIANT -> Side.DIRE;
      case DIRE -> Side.RADIANT;
    };
  }
}
