package com.ako.dbuff.service.replay.analysis.skillstat;

import com.ako.dbuff.dao.model.SkillPickStatDomain;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class SkillStatMathTest {

  private static SkillPickStatDomain pair(long games, long wins, long[] without) {
    return SkillPickStatDomain.builder()
        .kind(SkillStatKind.SKILL_PAIR)
        .games(games)
        .wins(wins)
        .firstGamesWithout(without[0])
        .firstWinsWithout(without[1])
        .secondGamesWithout(without[2])
        .secondWinsWithout(without[3])
        .build();
  }

  @Test
  void aSmallSampleNeverRanksAboveASolidOneWithTheSameRate() {
    assertThat(SkillStatMath.wilsonLowerBound(3, 3))
        .isLessThan(SkillStatMath.wilsonLowerBound(60, 100));
    assertThat(SkillStatMath.wilsonLowerBound(50, 100)).isCloseTo(0.4038, within(0.001));
    assertThat(SkillStatMath.wilsonLowerBound(55, 100)).isCloseTo(0.4524442703164345, within(1e-9));
    assertThat(SkillStatMath.wilsonLowerBound(0, 10)).isCloseTo(0.0, within(1e-9));
    assertThat(SkillStatMath.wilsonLowerBound(3100, 5000))
        .isCloseTo(0.6064584966391765, within(1e-9));
  }

  @Test
  void noGamesRankZero() {
    assertThat(SkillStatMath.wilsonLowerBound(0, 0)).isZero();
  }

  @Test
  void liftIsThePairRateMinusTheGamesWeightedRateWithoutThePair() {
    SkillPickStatDomain row = pair(14, 8, new long[] {20, 8, 10, 6});

    assertThat(SkillStatMath.liftPoints(row).getAsDouble())
        .isCloseTo(100 * (8 / 14.0 - 14 / 30.0), within(1e-9));
  }

  @Test
  void aSkillWithNoGamesWithoutThePairMeansNoBaselineAndNoLift() {
    assertThat(SkillStatMath.liftPoints(pair(10, 6, new long[] {0, 0, 10, 5}))).isEmpty();
    assertThat(SkillStatMath.liftPoints(pair(10, 6, new long[] {10, 5, 0, 0}))).isEmpty();
    assertThat(SkillStatMath.liftPoints(pair(10, 6, new long[] {0, 0, 0, 0}))).isEmpty();
  }

  @Test
  void aPairNeverSeenOrAnotherKindHasNoLift() {
    assertThat(SkillStatMath.liftPoints(pair(0, 0, new long[] {5, 2, 5, 2}))).isEmpty();
    assertThat(
            SkillStatMath.liftPoints(
                SkillPickStatDomain.builder().kind(SkillStatKind.SKILL).games(5L).wins(2L).build()))
        .isEmpty();
  }
}
