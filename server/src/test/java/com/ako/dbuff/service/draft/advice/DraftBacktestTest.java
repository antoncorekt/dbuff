package com.ako.dbuff.service.draft.advice;

import com.ako.dbuff.service.draft.DraftState;
import com.ako.dbuff.service.draft.DraftState.Cell;
import com.ako.dbuff.service.draft.DraftState.Player;
import com.ako.dbuff.service.draft.DraftState.PoolCell;
import com.ako.dbuff.service.draft.DraftState.Recognised;
import com.ako.dbuff.service.draft.DraftState.Side;
import com.ako.dbuff.service.draft.advice.DraftAdvice.Pick;
import com.ako.dbuff.service.draft.advice.DraftFigures.HeroSkill;
import com.ako.dbuff.service.draft.advice.TurnOrder.Seat;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillPair;
import com.ako.dbuff.service.windrun.GlobalSkillStat;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The model of the planner against stored drafts. Needs {@code ~/dbuff-fixtures}; neither the
 * drafts nor the Windrun figures are committed. The pair file only makes the timed plan realistic.
 */
@Tag("replay")
class DraftBacktestTest {
  private static final Path FIXTURES = Path.of(System.getProperty("user.home"), "dbuff-fixtures");
  private static final Path DRAFTS = FIXTURES.resolve("draft/drafts.csv");
  private static final Path ABILITIES = FIXTURES.resolve("windrun/abilities.json");
  private static final Path PAIRS = FIXTURES.resolve("windrun/ability-pairs.json");
  private static final Path REPORT = FIXTURES.resolve("draft/out/backtest.md");
  private static final long FIRST_DIRE_SLOT = 128;
  private static final int HEROES_IN_A_POOL = 12;
  private static final int TIMED_RUNS = 5;

  private static final Map<Long, GlobalSkillStat> SKILLS = new HashMap<>();
  private static final Map<Long, GlobalSkillStat> HEROES = new HashMap<>();
  private static final Map<Long, Long> OWNERS = new HashMap<>();
  private static final Map<String, List<Row>> BY_MATCH = new LinkedHashMap<>();
  private static final Set<Long> ULTIMATES = new HashSet<>();
  private static DraftFigures figures;

  /** One pool skill of a match; {@code turn} and {@code slot} are null when not stored. */
  private record Row(long skill, boolean picked, Integer turn, Long slot) {}

  private record Draft(List<PoolCell> pool, List<Row> picks) {}

  private static final class Guesses {
    long all;
    long right;
    long free;
    long saidTaken;
    long saidTakenRight;

    void add(boolean predictedTaken, boolean taken) {
      all++;
      right += predictedTaken == taken ? 1 : 0;
      free += taken ? 0 : 1;
      saidTaken += predictedTaken ? 1 : 0;
      saidTakenRight += predictedTaken && taken ? 1 : 0;
    }
  }

  @BeforeAll
  static void load() throws IOException {
    assumeTrue(Files.isRegularFile(DRAFTS), "no " + DRAFTS);
    assumeTrue(Files.isRegularFile(ABILITIES), "no " + ABILITIES);
    ObjectMapper json = new ObjectMapper();
    for (JsonNode row : json.readTree(ABILITIES.toFile()).at("/data/abilityStats")) {
      long id = row.get("abilityId").asLong();
      // The dump writes a hero as the ability with the negated hero id.
      Map<Long, GlobalSkillStat> into = id < 0 ? HEROES : SKILLS;
      into.put(
          Math.abs(id),
          new GlobalSkillStat(
              Math.abs(id),
              null,
              row.get("numPicks").asLong(),
              row.get("wins").asLong(),
              row.get("avgPickPosition").asDouble()));
      if (row.has("ownerHero")) {
        OWNERS.put(id, row.get("ownerHero").asLong());
      }
    }
    figures = figures(json);
    List<String> lines = Files.readAllLines(DRAFTS);
    assertThat(lines.getFirst())
        .isEqualTo("match_id,ability_id,pick_order,turn_number,player_slot,ultimate");
    for (String line : lines.subList(1, lines.size())) {
      String[] cols = line.split(",", -1);
      BY_MATCH
          .computeIfAbsent(cols[0], match -> new ArrayList<>())
          .add(
              new Row(
                  Long.parseLong(cols[1]),
                  !cols[2].isEmpty(),
                  cols[3].isEmpty() ? null : Integer.valueOf(cols[3]),
                  cols[4].isEmpty() ? null : Long.valueOf(cols[4])));
      if (cols[5].equals("t")) {
        ULTIMATES.add(Long.parseLong(cols[1]));
      }
    }
  }

  private static DraftFigures figures(ObjectMapper json) throws IOException {
    Map<SkillPair, GlobalSkillStat> pairs = new HashMap<>();
    Map<HeroSkill, GlobalSkillStat> heroSkills = new HashMap<>();
    if (Files.isRegularFile(PAIRS)) {
      for (JsonNode row : json.readTree(PAIRS.toFile()).at("/data/abilityPairs")) {
        long one = row.get("abilityIdOne").asLong();
        long two = row.get("abilityIdTwo").asLong();
        long games = row.get("numPicks").asLong();
        long wins = row.get("wins").asLong();
        if (one > 0 && two > 0) {
          SkillPair pair = SkillPair.of(one, two);
          pairs.put(pair, new GlobalSkillStat(pair.first(), pair.second(), games, wins));
        } else if (one > 0 || two > 0) {
          long hero = -Math.min(one, two);
          long skill = Math.max(one, two);
          heroSkills.put(new HeroSkill(hero, skill), new GlobalSkillStat(hero, skill, games, wins));
        }
      }
    }
    return new DraftFigures(SKILLS, HEROES, pairs, heroSkills, Map.of());
  }

  @Test
  void compares_the_model_with_the_stored_drafts() throws IOException {
    int withTurns = 0;
    int snake = 0;
    Guesses guesses = new Guesses();
    for (List<Row> rows : BY_MATCH.values()) {
      List<Row> turns =
          rows.stream()
              .filter(r -> r.turn() != null)
              .sorted(Comparator.comparing(Row::turn))
              .toList();
      if (turns.isEmpty()) {
        continue;
      }
      withTurns++;
      Optional<Map<Seat, Long>> slots = snakeSlots(turns, Side.RADIANT);
      Side first = Side.RADIANT;
      if (slots.isEmpty()) {
        slots = snakeSlots(turns, Side.DIRE);
        first = Side.DIRE;
      }
      if (slots.isPresent()) {
        snake++;
        predict(new Draft(pool(rows), turns), first, guesses);
      }
    }
    String timing = timeFullPlan();

    write(withTurns, snake, guesses, timing);
    assertThat(withTurns).as("drafts with known turns").isPositive();
    assertThat((double) snake / withTurns)
        .as("drafts that follow the snake")
        .isGreaterThanOrEqualTo(0.9);
  }

  /** Which player slot sits where, when every known turn fits the snake with that first side. */
  private static Optional<Map<Seat, Long>> snakeSlots(List<Row> turns, Side first) {
    Map<Seat, Long> slots = new HashMap<>();
    Set<Long> seated = new HashSet<>();
    for (Row row : turns) {
      Seat seat = TurnOrder.seat(row.turn(), first);
      Side side = row.slot() < FIRST_DIRE_SLOT ? Side.RADIANT : Side.DIRE;
      Long before = slots.putIfAbsent(seat, row.slot());
      if (side != seat.side()
          || (before != null && !before.equals(row.slot()))
          || (before == null && !seated.add(row.slot()))) {
        return Optional.empty();
      }
    }
    return Optional.of(slots);
  }

  private static List<PoolCell> pool(List<Row> rows) {
    Set<Long> ultimates = new HashSet<>();
    Set<Long> heroes = new HashSet<>();
    for (Row row : rows) {
      if (ULTIMATES.contains(row.skill())) {
        ultimates.add(row.skill());
        heroes.add(OWNERS.get(row.skill()));
      }
    }
    // An ultimate that no stored draft ever picked: the only unpicked skill of a hero that has
    // three or more skills in the pool and no known ultimate.
    if (heroes.size() < HEROES_IN_A_POOL) {
      Map<Long, List<Row>> byHero = new HashMap<>();
      rows.forEach(
          r -> byHero.computeIfAbsent(OWNERS.get(r.skill()), h -> new ArrayList<>()).add(r));
      byHero.forEach(
          (hero, own) -> {
            List<Row> unpicked = own.stream().filter(r -> !r.picked()).toList();
            if (!heroes.contains(hero) && own.size() >= 3 && unpicked.size() == 1) {
              ultimates.add(unpicked.getFirst().skill());
            }
          });
    }
    List<PoolCell> pool = new ArrayList<>();
    for (Row row : rows) {
      pool.add(
          new Recognised(
              new Cell(ultimates.contains(row.skill()), pool.size()),
              row.skill(),
              OWNERS.get(row.skill())));
    }
    return pool;
  }

  /**
   * At every turn with a known skill pick: which of the skills still free after it will be gone
   * when the player is next to move. Turns without a skill pick were hero picks, and which hero is
   * not stored, so the player is given the free pool hero the others would take.
   */
  private static void predict(Draft draft, Side first, Guesses guesses) {
    Map<Integer, Long> pickAt = new HashMap<>();
    draft.picks().forEach(r -> pickAt.put(r.turn(), r.skill()));
    int lastTurn = draft.picks().getLast().turn();
    List<Long> poolHeroes =
        draft.pool().stream()
            .map(c -> (Recognised) c)
            .filter(c -> c.cell().ultimate())
            .map(Recognised::ownerHeroId)
            .sorted(Comparator.comparingDouble(h -> HEROES.get(h).avgPickPosition()))
            .toList();
    for (Row now : draft.picks()) {
      var next = TurnOrder.nextTurn(now.turn(), first);
      if (next.isEmpty() || next.getAsInt() > lastTurn) {
        continue;
      }
      DraftState state = stateAfter(draft, first, now.turn(), pickAt, poolHeroes);
      Set<Pick> predicted =
          DraftPlanner.takenByOthers(state, figures, now.turn() + 1, next.getAsInt());
      Set<Long> predictedIds = new HashSet<>();
      predicted.forEach(
          p -> {
            if (p instanceof Pick.Skill skill) {
              predictedIds.add(skill.skillId());
            }
          });
      Map<Long, Integer> takenAt = new HashMap<>();
      draft.picks().forEach(r -> takenAt.put(r.skill(), r.turn()));
      for (PoolCell cell : draft.pool()) {
        long skill = ((Recognised) cell).skillId();
        int taken = takenAt.getOrDefault(skill, Integer.MAX_VALUE);
        if (taken > now.turn()) {
          guesses.add(predictedIds.contains(skill), taken < next.getAsInt());
        }
      }
    }
  }

  private static DraftState stateAfter(
      Draft draft, Side first, int turn, Map<Integer, Long> pickAt, List<Long> poolHeroes) {
    Map<Seat, List<Long>> held = new HashMap<>();
    Map<Seat, Long> heroes = new HashMap<>();
    for (int past = 1; past <= turn; past++) {
      Seat seat = TurnOrder.seat(past, first);
      Long skill = pickAt.get(past);
      if (skill != null) {
        held.computeIfAbsent(seat, s -> new ArrayList<>()).add(skill);
      } else {
        heroes.put(seat, poolHeroes.get(heroes.size()));
      }
    }
    return new DraftState(draft.pool(), players(held, heroes, Set.of()), first);
  }

  private static List<Player> players(
      Map<Seat, List<Long>> held, Map<Seat, Long> heroes, Set<Seat> focus) {
    List<Player> players = new ArrayList<>();
    long account = 1;
    for (Side side : Side.values()) {
      for (int row = 0; row < 5; row++) {
        Seat seat = new Seat(side, row);
        players.add(
            new Player(
                side,
                row,
                null,
                focus.contains(seat) ? account++ : null,
                held.getOrDefault(seat, List.of()),
                heroes.get(seat)));
      }
    }
    return players;
  }

  private static String timeFullPlan() {
    Set<Seat> focus = new HashSet<>();
    for (int row = 0; row < 5; row++) {
      focus.add(new Seat(Side.RADIANT, row));
    }
    DraftState state =
        new DraftState(
            pool(BY_MATCH.values().iterator().next()),
            players(Map.of(), Map.of(), focus),
            Side.RADIANT);
    List<String> millis = new ArrayList<>();
    for (int run = 0; run < TIMED_RUNS; run++) {
      long start = System.nanoTime();
      DraftAdvice advice = DraftPlanner.plan(state, figures, new PickScore.Priors(20, 300));
      millis.add(String.valueOf((System.nanoTime() - start) / 1_000_000));
      assertThat(advice.players()).hasSize(5);
    }
    return String.join(", ", millis);
  }

  private static void write(int withTurns, int snake, Guesses g, String timing) throws IOException {
    String report =
        String.format(
            Locale.ROOT,
            """
            # Draft planner backtest

            - Drafts: %d, with known turns: %d, following the snake: %d
            - "Free at the player's next turn", guesses: %d
            - Model right: %.1f%%
            - Always guessing the more frequent answer (%s) right: %.1f%%
            - Model said "gone": %d, right: %.1f%%
            - Skills that were gone: %d, foreseen: %.1f%%
            - Full plan before the first pick, five focus players, ms per run: %s
            - Pair figures: %d skill pairs, %d hero and skill pairs
            """,
            BY_MATCH.size(),
            withTurns,
            snake,
            g.all,
            percent(g.right, g.all),
            g.free * 2 >= g.all ? "free" : "gone",
            percent(Math.max(g.free, g.all - g.free), g.all),
            g.saidTaken,
            percent(g.saidTakenRight, g.saidTaken),
            g.all - g.free,
            percent(g.saidTakenRight, g.all - g.free),
            timing,
            figures.pairs().size(),
            figures.heroSkills().size());
    Files.createDirectories(REPORT.getParent());
    Files.writeString(REPORT, report);
    System.out.println(report);
  }

  private static double percent(long part, long whole) {
    return whole == 0 ? 0 : 100.0 * part / whole;
  }
}
