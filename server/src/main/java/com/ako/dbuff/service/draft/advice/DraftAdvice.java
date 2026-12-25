package com.ako.dbuff.service.draft.advice;

import com.ako.dbuff.service.draft.DraftState.Side;
import java.util.List;
import java.util.Optional;

/**
 * What to pick. {@code players} has every focus player, the one who picks next first and those with
 * nothing left to pick last. {@code threats} are the strongest free skills that no focus player
 * takes, best first.
 */
public record DraftAdvice(List<PlayerPlan> players, List<Pick.Skill> threats) {

  public DraftAdvice {
    players = List.copyOf(players);
    threats = List.copyOf(threats);
  }

  /** What a turn is spent on. */
  public sealed interface Pick {
    record Skill(long skillId, boolean ultimate) implements Pick {}

    record Hero(long heroId) implements Pick {}
  }

  /** Why the next pick is the one; the first that applies. */
  public enum Reason {
    /** The others are expected to take it before the player's next turn. */
    GONE_BEFORE_NEXT_TURN,
    /** It works with what the player already holds. */
    PAIR,
    /** The player's own record with it is better than the global one. */
    PERSONAL,
    /** It brings the most to the focus players as a whole. */
    STRONGEST
  }

  public record PlannedPick(int turn, Pick pick) {}

  /** {@code alternatives} are at most two, best first. */
  public record NextPick(int turn, Pick pick, Reason reason, List<Pick> alternatives) {
    public NextPick {
      alternatives = List.copyOf(alternatives);
    }
  }

  /** {@code next} is null when the player has nothing left to pick. */
  public record PlayerPlan(
      Side side, int row, long accountId, NextPick next, List<PlannedPick> later) {

    public PlayerPlan {
      later = List.copyOf(later);
    }

    public Optional<NextPick> nextPick() {
      return Optional.ofNullable(next);
    }
  }
}
