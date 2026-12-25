package com.ako.dbuff.service.draft;

import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;

/** What one screenshot of an Ability Draft says: the skill pool, the players and who began. */
public record DraftState(List<PoolCell> pool, List<Player> players, Side firstTurn) {

  public DraftState {
    pool = List.copyOf(pool);
    players = List.copyOf(players);
  }

  public enum Side {
    RADIANT,
    DIRE
  }

  /** A place on the board; ultimates and regular skills are counted apart, row by row. */
  public record Cell(boolean ultimate, int index) {}

  public sealed interface PoolCell {
    Cell cell();
  }

  /**
   * {@code ownerHeroId} is the hero the skill belongs to. That is the hero of the cell's group, but
   * for a filler: a skill of another hero in the group of a hero that has too few of its own. The
   * heroes of the pool are therefore the owners of the ultimates.
   */
  public record Recognised(Cell cell, long skillId, long ownerHeroId) implements PoolCell {}

  public record Unrecognised(Cell cell) implements PoolCell {}

  /**
   * One of the ten players. {@code row} counts from the top of the side's column; {@code name},
   * {@code accountId} and {@code heroId} are null while unknown.
   */
  public record Player(
      Side side, int row, String name, Long accountId, List<Long> skillIds, Long heroId) {

    public Player {
      skillIds = List.copyOf(skillIds);
    }

    public Optional<String> knownName() {
      return Optional.ofNullable(name);
    }

    public OptionalLong account() {
      return accountId == null ? OptionalLong.empty() : OptionalLong.of(accountId);
    }

    public OptionalLong heldHero() {
      return heroId == null ? OptionalLong.empty() : OptionalLong.of(heroId);
    }
  }
}
