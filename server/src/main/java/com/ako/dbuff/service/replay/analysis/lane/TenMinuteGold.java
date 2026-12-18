package com.ako.dbuff.service.replay.analysis.lane;

import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;

/**
 * The second verdict, as the external sites give it: the gold of each side at 10:00, averaged per
 * hero, and the lead of the higher side in percent of the lower. It ignores the laning window.
 */
final class TenMinuteGold {
  private static final double SECOND = 600;

  private final LaneProperties properties;

  TenMinuteGold(LaneProperties properties) {
    this.properties = properties;
  }

  record Reading(double average, double leadPercent, LaneResult result) {}

  /** The reading of the side {@code own}; null when either side has no gold known up to 10:00. */
  Reading decide(Map<Long, MinuteSeries> gold, List<LaneHero> own, List<LaneHero> enemy) {
    OptionalDouble ownAverage = average(gold, own);
    OptionalDouble enemyAverage = average(gold, enemy);
    if (ownAverage.isEmpty() || enemyAverage.isEmpty()) {
      return null;
    }
    double ownValue = ownAverage.getAsDouble();
    double enemyValue = enemyAverage.getAsDouble();
    double low = Math.min(ownValue, enemyValue);
    if (low <= 0) {
      return null;
    }
    double lead = 100 * (Math.max(ownValue, enemyValue) - low) / low;
    double signed = ownValue > enemyValue ? lead : ownValue < enemyValue ? -lead : 0;
    double band = properties.getTenMinuteEvenPercent();
    LaneResult result =
        signed > band ? LaneResult.WON : signed < -band ? LaneResult.LOST : LaneResult.EVEN;
    return new Reading(ownValue, signed, result);
  }

  private static OptionalDouble average(Map<Long, MinuteSeries> gold, List<LaneHero> side) {
    if (side.isEmpty()) {
      return OptionalDouble.empty();
    }
    double sum = 0;
    for (LaneHero hero : side) {
      MinuteSeries series = gold.get(hero.slot());
      if (series == null || !series.covers(0, SECOND)) {
        return OptionalDouble.empty();
      }
      sum += series.at(SECOND);
    }
    return OptionalDouble.of(sum / side.size());
  }
}
