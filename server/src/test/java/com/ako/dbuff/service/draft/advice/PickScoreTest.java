package com.ako.dbuff.service.draft.advice;

import com.ako.dbuff.service.draft.advice.DraftAdvice.Pick;
import com.ako.dbuff.service.draft.advice.DraftFigures.HeroSkill;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillCounts;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillPair;
import com.ako.dbuff.service.windrun.GlobalSkillStat;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class PickScoreTest {
  private static final long PLAYER = 7;
  private static final Pick.Skill A = new Pick.Skill(1, false);
  private static final Pick.Skill B = new Pick.Skill(2, false);
  private static final Pick.Hero HERO = new Pick.Hero(3);

  private static DraftFigures figures(
      Map<Long, Map<Long, SkillCounts>> players, long pairGames, long pairWins) {
    return new DraftFigures(
        Map.of(1L, stat(1, 1000, 550), 2L, stat(2, 1000, 500)),
        Map.of(3L, stat(3, 1000, 520)),
        pairGames == 0
            ? Map.of()
            : Map.of(SkillPair.of(1, 2), new GlobalSkillStat(1, 2L, pairGames, pairWins)),
        Map.of(new HeroSkill(3, 1), new GlobalSkillStat(3, 1L, 300, 210)),
        players);
  }

  private static GlobalSkillStat stat(long id, long games, long wins) {
    return new GlobalSkillStat(id, null, games, wins);
  }

  private static PickScore score(DraftFigures figures) {
    return new PickScore(figures, new PickScore.Priors(20, 300));
  }

  @Test
  void without_own_games_the_rate_is_the_global_one() {
    PickScore score = score(figures(Map.of(), 0, 0));

    assertThat(score.personalRate(PLAYER, A)).isEqualTo(0.55);
    assertThat(score.strength(PLAYER, A)).isEqualTo(0.55 - 0.5);
  }

  @Test
  void without_own_games_and_without_a_prior_the_rate_is_still_the_global_one() {
    PickScore score = new PickScore(figures(Map.of(), 0, 0), new PickScore.Priors(0, 0));

    assertThat(score.personalRate(PLAYER, A)).isEqualTo(0.55);
  }

  @Test
  void own_games_move_the_rate_more_the_more_there_are() {
    PickScore few = score(figures(Map.of(PLAYER, Map.of(1L, new SkillCounts(5, 0))), 0, 0));
    PickScore many = score(figures(Map.of(PLAYER, Map.of(1L, new SkillCounts(980, 0))), 0, 0));

    assertThat(few.personalRate(PLAYER, A)).isCloseTo(20 * 0.55 / 25, within(1e-9));
    assertThat(many.personalRate(PLAYER, A)).isCloseTo(20 * 0.55 / 1000, within(1e-9));
  }

  @Test
  void a_hero_has_no_personal_part() {
    PickScore score = score(figures(Map.of(PLAYER, Map.of(3L, new SkillCounts(100, 0))), 0, 0));

    assertThat(score.personalRate(PLAYER, HERO)).isEqualTo(0.52);
  }

  @Test
  void a_pair_the_dump_does_not_have_lifts_nothing() {
    assertThat(score(figures(Map.of(), 0, 0)).lift(A, B)).isZero();
    assertThat(score(figures(Map.of(), 0, 0)).lift(HERO, B)).isZero();
    assertThat(score(figures(Map.of(), 0, 0)).lift(HERO, HERO)).isZero();
  }

  @Test
  void the_lift_is_the_rate_above_both_and_shrinks_with_few_games() {
    // Expected together: 0.55 + 0.50 - 0.5 = 0.55.
    assertThat(score(figures(Map.of(), 300, 195)).lift(A, B))
        .isCloseTo((0.65 - 0.55) / 2, within(1e-9));
    assertThat(score(figures(Map.of(), 100, 65)).lift(A, B))
        .isCloseTo((0.65 - 0.55) / 4, within(1e-9));
    assertThat(score(figures(Map.of(), 300, 195)).lift(B, A))
        .isEqualTo(score(figures(Map.of(), 300, 195)).lift(A, B));
  }

  @Test
  void a_hero_lifts_a_skill_in_either_order() {
    PickScore score = score(figures(Map.of(), 0, 0));

    // Expected together: 0.52 + 0.55 - 0.5 = 0.57; seen 0.70 in 300 games.
    assertThat(score.lift(HERO, A)).isCloseTo(0.13 / 2, within(1e-9));
    assertThat(score.lift(A, HERO)).isEqualTo(score.lift(HERO, A));
  }
}
