package com.ako.dbuff.service.draft.advice;

import com.ako.dbuff.service.draft.DraftState;
import com.ako.dbuff.service.draft.DraftState.Cell;
import com.ako.dbuff.service.draft.DraftState.Player;
import com.ako.dbuff.service.draft.DraftState.PoolCell;
import com.ako.dbuff.service.draft.DraftState.Recognised;
import com.ako.dbuff.service.draft.DraftState.Side;
import com.ako.dbuff.service.draft.DraftState.Unrecognised;
import com.ako.dbuff.service.draft.advice.DraftAdvice.NextPick;
import com.ako.dbuff.service.draft.advice.DraftAdvice.Pick;
import com.ako.dbuff.service.draft.advice.DraftAdvice.PlannedPick;
import com.ako.dbuff.service.draft.advice.DraftAdvice.PlayerPlan;
import com.ako.dbuff.service.draft.advice.DraftAdvice.Reason;
import com.ako.dbuff.service.draft.advice.TurnOrder.Seat;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillCounts;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillPair;
import com.ako.dbuff.service.windrun.GlobalSkillStat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.LongStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DraftPlannerTest {
  private static final PickScore.Priors PRIORS = new PickScore.Priors(20, 300);
  private static final Seat FIRST = new Seat(Side.RADIANT, 0);
  private static final Seat LAST = new Seat(Side.DIRE, 4);

  private final List<PoolCell> pool = new ArrayList<>();
  private final Map<Long, GlobalSkillStat> skills = new HashMap<>();
  private final Map<Long, GlobalSkillStat> heroes = new HashMap<>();
  private final Map<SkillPair, GlobalSkillStat> pairs = new HashMap<>();
  private final Map<Long, Map<Long, SkillCounts>> players = new HashMap<>();
  private final Map<Seat, Long> focus = new HashMap<>();
  private final Map<Seat, List<Long>> held = new HashMap<>();
  private final Map<Seat, Long> heldHeroes = new HashMap<>();

  private void regular(long id, double rate, double position) {
    pool.add(new Recognised(new Cell(false, pool.size()), id, 900));
    skills.put(id, stat(id, rate, position));
  }

  /** An ultimate and, with it, the hero in the pool. */
  private void ultimate(long id, long hero, double rate, double position, double heroRate) {
    pool.add(new Recognised(new Cell(true, pool.size()), id, hero));
    skills.put(id, stat(id, rate, position));
    heroes.put(hero, stat(hero, heroRate, position + 1));
  }

  /** Skills of position 10 and up that only the others want. */
  private void fillers(int count) {
    for (int i = 0; i < count; i++) {
      regular(500 + i, 0.40, 10 + i);
    }
  }

  /** 12 ultimates with their heroes and 36 regular skills, rates and positions all different. */
  private void fullPool() {
    for (int i = 0; i < 12; i++) {
      ultimate(101 + i, 1 + i, 0.45 + i * 0.01, 3 + i * 3, 0.56 - i * 0.01);
    }
    for (int i = 0; i < 36; i++) {
      regular(201 + i, 0.40 + (i * 7 % 36) * 0.005, 1 + i);
    }
  }

  private static GlobalSkillStat stat(long id, double rate, double position) {
    return new GlobalSkillStat(id, null, 1000, Math.round(rate * 1000), position);
  }

  private DraftState state() {
    List<Player> list = new ArrayList<>();
    for (Side side : Side.values()) {
      for (int row = 0; row < 5; row++) {
        Seat seat = new Seat(side, row);
        list.add(
            new Player(
                side,
                row,
                null,
                focus.get(seat),
                held.getOrDefault(seat, List.of()),
                heldHeroes.get(seat)));
      }
    }
    return new DraftState(pool, list, Side.RADIANT);
  }

  private DraftAdvice plan() {
    DraftFigures figures = new DraftFigures(skills, heroes, pairs, Map.of(), players);
    return DraftPlanner.plan(state(), figures, PRIORS);
  }

  private static Pick.Skill skill(long id) {
    return new Pick.Skill(id, false);
  }

  private static List<Pick> allPicks(PlayerPlan plan) {
    return Stream.concat(
            plan.nextPick().stream().map(NextPick::pick),
            plan.later().stream().map(PlannedPick::pick))
        .toList();
  }

  @Test
  void takes_now_what_is_gone_before_the_next_turn_and_leaves_what_comes_back() {
    focus.put(FIRST, 1L);
    regular(1, 0.60, 2);
    regular(2, 0.62, 90);
    fillers(30);

    PlayerPlan plan = plan().players().getFirst();

    NextPick next = plan.next();
    assertThat(next.turn()).isEqualTo(1);
    assertThat(next.pick()).isEqualTo(skill(1));
    assertThat(next.reason()).isEqualTo(Reason.GONE_BEFORE_NEXT_TURN);
    assertThat(next.alternatives()).hasSize(2).doesNotContain(skill(1));
    // Turns 20 and 21 are both his, and until then nobody wants it.
    assertThat(plan.later()).extracting(PlannedPick::pick).contains(skill(2));
    assertThat(plan.later().getFirst().turn()).isEqualTo(20);
  }

  @Test
  void a_team_mate_who_follows_the_plan_leaves_the_pick_to_this_player() {
    focus.put(FIRST, 1L);
    focus.put(new Seat(Side.DIRE, 0), 2L);
    regular(1, 0.60, 2);
    fillers(30);

    NextPick next = plan().players().getFirst().next();

    assertThat(next.pick()).isEqualTo(skill(1));
    assertThat(next.reason()).isEqualTo(Reason.GONE_BEFORE_NEXT_TURN);
  }

  @Test
  void the_others_take_a_skill_without_a_pick_position_last() {
    pool.add(new Recognised(new Cell(false, 0), 1, 900));
    skills.put(1L, new GlobalSkillStat(1, null, 1000, 600));
    regular(2, 0.50, 90);
    DraftFigures figures = new DraftFigures(skills, heroes, pairs, Map.of(), players);

    assertThat(DraftPlanner.takenByOthers(state(), figures, 1, 2)).containsExactly(skill(2));
  }

  @Test
  void a_player_read_with_more_picks_than_a_draft_allows_still_gets_a_plan() {
    fullPool();
    focus.put(FIRST, 1L);
    held.put(FIRST, List.of(9001L, 9002L, 9003L, 9004L, 9005L, 9006L));

    List<Pick> picks = allPicks(plan().players().getFirst());

    assertThat(picks).singleElement().isInstanceOf(Pick.Hero.class);
  }

  @Test
  void a_skill_is_gone_when_only_the_players_other_pick_would_have_saved_it() {
    focus.put(FIRST, 1L);
    // Eighteen others pick before turn 20, and eighteen fillers come before this skill.
    regular(1, 0.60, 27.5);
    fillers(30);

    NextPick next = plan().players().getFirst().next();

    assertThat(next.pick()).isEqualTo(skill(1));
    assertThat(next.reason()).isEqualTo(Reason.GONE_BEFORE_NEXT_TURN);
  }

  @Test
  void a_weak_ultimate_is_taken_rather_than_left_until_none_is_free() {
    focus.put(FIRST, 1L);
    ultimate(101, 1, 0.40, 90, 0.56);
    regular(1, 0.60, 80);
    regular(2, 0.60, 81);
    regular(3, 0.60, 82);
    fillers(30);

    PlayerPlan plan = plan().players().getFirst();

    assertThat(allPicks(plan)).contains(new Pick.Skill(101, true));
  }

  @Test
  void the_strongest_is_the_reason_when_nothing_else_is() {
    focus.put(FIRST, 1L);
    regular(1, 0.60, 80);
    regular(2, 0.55, 90);
    fillers(30);
    held.put(FIRST, List.of(8L, 9L));

    NextPick next = plan().players().getFirst().next();

    assertThat(next.pick()).isEqualTo(skill(1));
    assertThat(next.reason()).isEqualTo(Reason.STRONGEST);
  }

  @Test
  void a_pair_with_a_held_skill_wins_and_is_named() {
    focus.put(FIRST, 1L);
    regular(1, 0.50, 80);
    regular(2, 0.55, 90);
    regular(3, 0.50, 95);
    fillers(30);
    held.put(FIRST, List.of(3L, 8L));
    pairs.put(SkillPair.of(1, 3), new GlobalSkillStat(1, 3L, 3000, 2100));

    NextPick next = plan().players().getFirst().next();

    assertThat(next.pick()).isEqualTo(skill(1));
    assertThat(next.reason()).isEqualTo(Reason.PAIR);
  }

  @Test
  void the_own_record_wins_and_is_named() {
    focus.put(FIRST, 1L);
    regular(1, 0.50, 80);
    regular(2, 0.55, 90);
    fillers(30);
    players.put(1L, Map.of(1L, new SkillCounts(80, 60)));
    held.put(FIRST, List.of(8L, 9L));

    NextPick next = plan().players().getFirst().next();

    assertThat(next.pick()).isEqualTo(skill(1));
    assertThat(next.reason()).isEqualTo(Reason.PERSONAL);
  }

  @Test
  void equal_picks_go_to_the_lower_position_then_the_lower_id() {
    focus.put(FIRST, 1L);
    regular(9, 0.50, 4);
    regular(8, 0.50, 3);
    regular(7, 0.50, 4);

    NextPick next = plan().players().getFirst().next();

    assertThat(next.pick()).isEqualTo(skill(8));
    assertThat(next.alternatives()).containsExactly(skill(7), skill(9));
  }

  @Test
  void focus_players_of_both_sides_share_the_pool_within_their_room() {
    fullPool();
    for (int row = 0; row < 3; row++) {
      focus.put(new Seat(Side.RADIANT, row), 10L + row);
    }
    focus.put(new Seat(Side.DIRE, 1), 20L);
    focus.put(new Seat(Side.DIRE, 4), 21L);

    DraftAdvice advice = plan();

    assertThat(advice.players()).hasSize(5);
    assertThat(advice.players()).extracting(p -> p.next().turn()).isSorted();
    assertThat(advice.players().stream().flatMap(p -> allPicks(p).stream()))
        .hasSize(25)
        .doesNotHaveDuplicates();
    for (PlayerPlan plan : advice.players()) {
      List<Pick> picks = allPicks(plan);
      assertThat(picks).filteredOn(Pick.Hero.class::isInstance).hasSize(1);
      assertThat(picks)
          .filteredOn(p -> p instanceof Pick.Skill skill && skill.ultimate())
          .hasSize(1);
      assertThat(picks)
          .filteredOn(p -> p instanceof Pick.Skill skill && !skill.ultimate())
          .hasSize(3);
    }
  }

  @Test
  void gives_no_second_hero_or_ultimate_and_no_fourth_regular_skill() {
    fullPool();
    focus.put(FIRST, 1L);
    held.put(FIRST, List.of(101L, 201L, 202L, 203L));

    PlayerPlan plan = plan().players().getFirst();

    assertThat(allPicks(plan)).singleElement().isInstanceOf(Pick.Hero.class);
  }

  @Test
  void a_held_skill_that_is_not_on_the_board_still_counts() {
    fullPool();
    focus.put(FIRST, 1L);
    held.put(FIRST, List.of(9001L, 9002L, 9003L));
    heldHeroes.put(FIRST, 1L);

    List<Pick> picks = allPicks(plan().players().getFirst());

    assertThat(picks)
        .singleElement()
        .satisfies(p -> assertThat(((Pick.Skill) p).ultimate()).isTrue());
  }

  @Test
  void the_last_turn_is_one_pick_and_after_it_the_player_is_done() {
    fullPool();
    focus.put(LAST, 1L);
    List<Long> regulars = LongStream.rangeClosed(201, 236).boxed().toList();
    long nextId = 0;
    for (Side side : Side.values()) {
      for (int row = 0; row < 5; row++) {
        Seat seat = new Seat(side, row);
        List<Long> own = new ArrayList<>();
        own.add(101 + nextId);
        for (int i = 0; i < 3; i++) {
          own.add(regulars.get((int) (nextId * 3 + i)));
        }
        held.put(seat, own);
        if (!seat.equals(LAST)) {
          heldHeroes.put(seat, 1 + nextId);
        }
        nextId++;
      }
    }

    PlayerPlan last = plan().players().getFirst();

    assertThat(last.next().turn()).isEqualTo(50);
    assertThat(last.next().pick()).isInstanceOf(Pick.Hero.class);
    assertThat(last.later()).isEmpty();

    heldHeroes.put(LAST, 10L);
    PlayerPlan done = plan().players().getFirst();

    assertThat(done.nextPick()).isEmpty();
    assertThat(done.later()).isEmpty();
  }

  @Test
  void a_cell_that_is_not_recognised_is_left_out() {
    focus.put(FIRST, 1L);
    regular(1, 0.60, 80);
    fillers(30);
    DraftAdvice without = plan();
    pool.add(new Unrecognised(new Cell(false, 40)));
    pool.add(new Unrecognised(new Cell(true, 3)));

    assertThat(plan()).isEqualTo(without);
  }

  @Test
  void the_same_state_gives_the_same_advice() {
    fullPool();
    focus.put(FIRST, 1L);
    focus.put(LAST, 2L);

    assertThat(plan()).isEqualTo(plan());
  }

  @Test
  void the_threats_are_the_five_best_free_skills_the_plan_leaves() {
    fullPool();
    focus.put(FIRST, 1L);
    held.put(new Seat(Side.DIRE, 0), List.of(112L));

    DraftAdvice advice = plan();

    List<Pick> planned = allPicks(advice.players().getFirst());
    assertThat(advice.threats())
        .hasSize(5)
        .noneMatch(planned::contains)
        .extracting(Pick.Skill::skillId)
        .doesNotContain(112L);
    assertThat(advice.threats())
        .extracting(s -> skills.get(s.skillId()).wins())
        .isSortedAccordingTo((a, b) -> Long.compare(b, a));
    long weakestThreat = skills.get(advice.threats().getLast().skillId()).wins();
    assertThat(skills.values())
        .filteredOn(s -> s.firstId() != 112 && s.wins() > weakestThreat)
        .allMatch(
            s ->
                Stream.concat(planned.stream(), advice.threats().stream())
                    .anyMatch(
                        p -> p instanceof Pick.Skill skill && skill.skillId() == s.firstId()));
  }
}
