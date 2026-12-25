package com.ako.dbuff.service.draft.advice;

import com.ako.dbuff.service.draft.DraftState;
import com.ako.dbuff.service.draft.DraftState.Player;
import com.ako.dbuff.service.draft.DraftState.PoolCell;
import com.ako.dbuff.service.draft.DraftState.Recognised;
import com.ako.dbuff.service.draft.DraftState.Unrecognised;
import com.ako.dbuff.service.draft.advice.DraftAdvice.NextPick;
import com.ako.dbuff.service.draft.advice.DraftAdvice.Pick;
import com.ako.dbuff.service.draft.advice.DraftAdvice.PlannedPick;
import com.ako.dbuff.service.draft.advice.DraftAdvice.PlayerPlan;
import com.ako.dbuff.service.draft.advice.DraftAdvice.Reason;
import com.ako.dbuff.service.draft.advice.TurnOrder.Seat;
import com.ako.dbuff.service.windrun.GlobalSkillStat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Plans the rest of a draft for the players with an account id, the focus players. The others are
 * expected to take the free pick with the lowest average pick position that they have room for. At
 * each focus turn every pick the player has room for is tried, the rest of the draft is played out
 * with every focus player taking his best at the moment, and the pick with the highest total of all
 * focus players wins. So a skill that would still be there later is left for later. Ties go to the
 * lower pick position, then the lower id.
 *
 * <p>The turn to move is the number of picks held plus one. Cells that are not recognised are left
 * out, and the heroes of the pool are the owners of the recognised ultimates.
 */
public final class DraftPlanner {
  private static final int ALTERNATIVES = 2;
  private static final int THREATS = 5;
  private static final int ULTIMATE_SKILLS = 1;
  private static final int HEROES = 1;
  private static final int REGULAR_SKILLS = TurnOrder.ROUNDS - ULTIMATE_SKILLS - HEROES;
  // A pair or a personal record is named as the reason from one percentage point on.
  private static final double NOTABLE = 0.01;
  // Totals are compared to nine places: the same figures added in another order are one total.
  private static final double TOTAL_SCALE = 1e9;
  // More than any difference of gains: a turn left unused is worse than any pick.
  private static final double FILLED_TURN = 100;
  private static final int NONE = -1;

  private DraftPlanner() {}

  public static DraftAdvice plan(DraftState state, DraftFigures figures, PickScore.Priors priors) {
    PickScore score = new PickScore(figures, priors);
    Table table = Table.of(state, figures, score);
    Board board = table.board.copy();
    Map<Seat, NextPick> next = new HashMap<>();
    Map<Seat, List<PlannedPick>> later = new HashMap<>();
    Set<Integer> planned = new HashSet<>();
    for (int turn = table.turnToMove; turn <= TurnOrder.TURNS; turn++) {
      Seat seat = TurnOrder.seat(turn, state.firstTurn());
      int player = table.playerAt(seat);
      if (!table.isFocus(player)) {
        board.take(player, table.otherPick(board, player, NONE));
        continue;
      }
      List<Integer> ranked = table.ranked(board, player, turn, state.firstTurn());
      if (ranked.isEmpty()) {
        continue;
      }
      int best = ranked.getFirst();
      Pick pick = table.picks.get(best);
      if (next.containsKey(seat)) {
        later.computeIfAbsent(seat, s -> new ArrayList<>()).add(new PlannedPick(turn, pick));
      } else {
        next.put(
            seat,
            new NextPick(
                turn,
                pick,
                table.reason(board, player, best, turn, state.firstTurn()),
                ranked.stream().skip(1).limit(ALTERNATIVES).map(table.picks::get).toList()));
      }
      planned.add(best);
      board.take(player, best);
    }
    return new DraftAdvice(playerPlans(state, next, later), table.threats(planned));
  }

  /**
   * What the players are expected to take in the turns from {@code fromTurn} up to, not with,
   * {@code untilTurn} when none of them follows advice. The backtest holds this against real
   * drafts.
   */
  static Set<Pick> takenByOthers(
      DraftState state, DraftFigures figures, int fromTurn, int untilTurn) {
    Table table = Table.of(state, figures, new PickScore(figures, new PickScore.Priors(0, 0)));
    Board board = table.board.copy();
    Set<Pick> taken = new LinkedHashSet<>();
    for (int turn = fromTurn; turn < untilTurn; turn++) {
      int player = table.playerAt(TurnOrder.seat(turn, state.firstTurn()));
      int pick = table.otherPick(board, player, NONE);
      if (pick != NONE) {
        taken.add(table.picks.get(pick));
        board.take(player, pick);
      }
    }
    return taken;
  }

  private static List<PlayerPlan> playerPlans(
      DraftState state, Map<Seat, NextPick> next, Map<Seat, List<PlannedPick>> later) {
    Comparator<PlayerPlan> order =
        Comparator.comparingInt(
                (PlayerPlan p) -> p.nextPick().map(NextPick::turn).orElse(TurnOrder.TURNS + 1))
            .thenComparing(PlayerPlan::side)
            .thenComparingInt(PlayerPlan::row);
    return state.players().stream()
        .filter(p -> p.account().isPresent())
        .map(
            p -> {
              Seat seat = new Seat(p.side(), p.row());
              return new PlayerPlan(
                  p.side(),
                  p.row(),
                  p.account().getAsLong(),
                  next.get(seat),
                  later.getOrDefault(seat, List.of()));
            })
        .sorted(order)
        .toList();
  }

  private enum Kind {
    REGULAR(REGULAR_SKILLS),
    ULTIMATE(ULTIMATE_SKILLS),
    HERO(HEROES);

    private final int perPlayer;

    Kind(int perPlayer) {
      this.perPlayer = perPlayer;
    }

    static Kind of(Pick pick) {
      return switch (pick) {
        case Pick.Skill skill -> skill.ultimate() ? ULTIMATE : REGULAR;
        case Pick.Hero hero -> HERO;
      };
    }
  }

  /** What changes while a draft is played out: what is taken and what each player holds. */
  private static final class Board {
    private final Kind[] kinds;
    private final boolean[] taken;
    private final int[][] held;
    private final int[] heldCount;
    private final int[][] kindCount;

    Board(Kind[] kinds, int players) {
      this.kinds = kinds;
      taken = new boolean[kinds.length];
      held = new int[players][TurnOrder.ROUNDS];
      heldCount = new int[players];
      kindCount = new int[players][Kind.values().length];
    }

    private Board(Board other) {
      kinds = other.kinds;
      taken = other.taken.clone();
      held = new int[other.held.length][];
      kindCount = new int[other.held.length][];
      for (int player = 0; player < held.length; player++) {
        held[player] = other.held[player].clone();
        kindCount[player] = other.kindCount[player].clone();
      }
      heldCount = other.heldCount.clone();
    }

    Board copy() {
      return new Board(this);
    }

    boolean legal(int player, int pick) {
      Kind kind = kinds[pick];
      return !taken[pick] && kindCount[player][kind.ordinal()] < kind.perPlayer;
    }

    void take(int player, int pick) {
      if (pick == NONE) {
        return;
      }
      taken[pick] = true;
      // A screenshot read wrongly can give a player more than a draft allows.
      if (heldCount[player] < TurnOrder.ROUNDS) {
        held[player][heldCount[player]++] = pick;
      }
      kindCount[player][kinds[pick].ordinal()]++;
    }
  }

  /** The draft as numbers: the picks in the order the others take them and their worth. */
  private static final class Table {
    private final List<Pick> picks;
    private final Board board;
    private final Map<Seat, Integer> seats = new HashMap<>();
    private final PickScore score;
    private final Long[] accounts;
    private final double[][] strength;
    private final double[][] lift;
    private final Set<Pick> pool;
    private int turnToMove = 1;

    private Table(List<Pick> picks, Set<Pick> pool, List<Player> players, PickScore score) {
      this.picks = picks;
      this.pool = pool;
      this.score = score;
      // One more for a seat of which the screenshot says nothing.
      int count = players.size() + 1;
      accounts = new Long[count];
      strength = new double[count][];
      for (int i = 0; i < players.size(); i++) {
        Player player = players.get(i);
        seats.put(new Seat(player.side(), player.row()), i);
        accounts[i] = player.accountId();
        if (player.accountId() != null) {
          long account = player.accountId();
          strength[i] = picks.stream().mapToDouble(p -> score.strength(account, p)).toArray();
        }
      }
      lift = new double[picks.size()][picks.size()];
      for (int a = 0; a < picks.size(); a++) {
        for (int b = 0; b < a; b++) {
          lift[a][b] = score.lift(picks.get(a), picks.get(b));
          lift[b][a] = lift[a][b];
        }
      }
      board = new Board(picks.stream().map(Kind::of).toArray(Kind[]::new), count);
    }

    static Table of(DraftState state, DraftFigures figures, PickScore score) {
      Map<Long, Pick.Skill> skills = new HashMap<>();
      Set<Pick> pool = new LinkedHashSet<>();
      for (PoolCell cell : state.pool()) {
        switch (cell) {
          case Recognised recognised -> {
            Pick.Skill skill = new Pick.Skill(recognised.skillId(), recognised.cell().ultimate());
            skills.put(skill.skillId(), skill);
            pool.add(skill);
            if (skill.ultimate()) {
              pool.add(new Pick.Hero(recognised.ownerHeroId()));
            }
          }
          case Unrecognised unrecognised -> {}
        }
      }
      List<List<Pick>> held = state.players().stream().map(p -> heldBy(p, skills)).toList();
      Set<Pick> all = new LinkedHashSet<>(pool);
      held.forEach(all::addAll);
      List<Pick> picks = all.stream().sorted(othersOrder(figures)).toList();
      Table table = new Table(picks, pool, state.players(), score);
      for (int player = 0; player < held.size(); player++) {
        for (Pick pick : held.get(player)) {
          table.board.take(player, picks.indexOf(pick));
          table.turnToMove++;
        }
      }
      return table;
    }

    /**
     * A held skill that is not on the board as read has no known kind: it counts as a regular one
     * while the player has room for that.
     */
    private static List<Pick> heldBy(Player player, Map<Long, Pick.Skill> pool) {
      List<Pick> held = new ArrayList<>();
      List<Long> unknown = new ArrayList<>();
      int regular = 0;
      for (long id : player.skillIds()) {
        Pick.Skill skill = pool.get(id);
        if (skill == null) {
          unknown.add(id);
        } else {
          held.add(skill);
          regular += skill.ultimate() ? 0 : 1;
        }
      }
      for (long id : unknown) {
        held.add(new Pick.Skill(id, regular >= REGULAR_SKILLS));
        regular++;
      }
      player.heldHero().ifPresent(hero -> held.add(new Pick.Hero(hero)));
      return held;
    }

    private static Comparator<Pick> othersOrder(DraftFigures figures) {
      Comparator<Pick> position =
          Comparator.comparing(
              p -> position(figures, p), Comparator.nullsLast(Comparator.naturalOrder()));
      return position.thenComparingLong(Table::id).thenComparing(p -> Kind.of(p));
    }

    private static Double position(DraftFigures figures, Pick pick) {
      GlobalSkillStat stat = figures.stat(pick);
      return stat == null ? null : stat.avgPickPosition();
    }

    private static long id(Pick pick) {
      return switch (pick) {
        case Pick.Skill skill -> skill.skillId();
        case Pick.Hero hero -> hero.heroId();
      };
    }

    int playerAt(Seat seat) {
      return seats.getOrDefault(seat, accounts.length - 1);
    }

    boolean isFocus(int player) {
      return accounts[player] != null;
    }

    private double gain(Board on, int player, int pick) {
      double gain = strength[player][pick];
      for (int i = 0; i < on.heldCount[player]; i++) {
        gain += lift[pick][on.held[player][i]];
      }
      return gain;
    }

    int otherPick(Board on, int player, int excluded) {
      for (int pick = 0; pick < picks.size(); pick++) {
        if (pick != excluded && on.legal(player, pick)) {
          return pick;
        }
      }
      return NONE;
    }

    private int focusPick(Board on, int player, int excluded) {
      int best = NONE;
      double bestGain = 0;
      for (int pick = 0; pick < picks.size(); pick++) {
        if (pick == excluded || !on.legal(player, pick)) {
          continue;
        }
        double gain = gain(on, player, pick);
        if (best == NONE || gain > bestGain) {
          best = pick;
          bestGain = gain;
        }
      }
      return best;
    }

    /** The player's legal picks of this turn, the one with the highest total first. */
    List<Integer> ranked(Board on, int player, int turn, DraftState.Side firstTurn) {
      record Option(int pick, long total) {}
      List<Option> options = new ArrayList<>();
      for (int pick = 0; pick < picks.size(); pick++) {
        if (!on.legal(player, pick)) {
          continue;
        }
        double gain = gain(on, player, pick);
        Board after = on.copy();
        after.take(player, pick);
        double total = gain + playOut(after, turn + 1, firstTurn);
        options.add(new Option(pick, Math.round(total * TOTAL_SCALE)));
      }
      // The sort is stable and the picks are in the others' order, which settles ties.
      options.sort(Comparator.comparingLong(Option::total).reversed());
      return options.stream().map(Option::pick).toList();
    }

    private double playOut(Board on, int fromTurn, DraftState.Side firstTurn) {
      double total = 0;
      for (int turn = fromTurn; turn <= TurnOrder.TURNS; turn++) {
        int player = playerAt(TurnOrder.seat(turn, firstTurn));
        if (isFocus(player)) {
          int pick = focusPick(on, player, NONE);
          if (pick != NONE) {
            total += FILLED_TURN + gain(on, player, pick);
            on.take(player, pick);
          }
        } else {
          on.take(player, otherPick(on, player, NONE));
        }
      }
      return total;
    }

    Reason reason(Board on, int player, int pick, int turn, DraftState.Side firstTurn) {
      if (goneBeforeNextTurn(on, pick, turn, firstTurn)) {
        return Reason.GONE_BEFORE_NEXT_TURN;
      }
      if (gain(on, player, pick) - strength[player][pick] >= NOTABLE) {
        return Reason.PAIR;
      }
      Pick chosen = picks.get(pick);
      if (score.personalRate(accounts[player], chosen) - score.globalRate(chosen) >= NOTABLE) {
        return Reason.PERSONAL;
      }
      return Reason.STRONGEST;
    }

    private boolean goneBeforeNextTurn(Board on, int pick, int turn, DraftState.Side firstTurn) {
      OptionalInt next = TurnOrder.nextTurn(turn, firstTurn);
      if (next.isEmpty()) {
        return false;
      }
      Board ahead = on.copy();
      // From this turn: the player takes something else now.
      for (int between = turn; between < next.getAsInt(); between++) {
        int player = playerAt(TurnOrder.seat(between, firstTurn));
        if (isFocus(player)) {
          // A team mate who follows the plan leaves it to this player.
          ahead.take(player, focusPick(ahead, player, pick));
        } else {
          int taken = otherPick(ahead, player, NONE);
          if (taken == pick) {
            return true;
          }
          ahead.take(player, taken);
        }
      }
      return false;
    }

    List<Pick.Skill> threats(Set<Integer> planned) {
      List<Pick.Skill> free = new ArrayList<>();
      for (int i = 0; i < picks.size(); i++) {
        if (!board.taken[i]
            && !planned.contains(i)
            && pool.contains(picks.get(i))
            && picks.get(i) instanceof Pick.Skill skill) {
          free.add(skill);
        }
      }
      free.sort(Comparator.comparingDouble((Pick.Skill s) -> score.globalRate(s)).reversed());
      return free.stream().limit(THREATS).toList();
    }
  }
}
