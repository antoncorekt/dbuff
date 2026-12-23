package com.ako.dbuff.service.replay.analysis.skillstat;

import java.time.Instant;
import java.time.ZoneOffset;

/** The games a count covers: started in {@code [fromEpoch, toEpoch)}, the match itself left out. */
public record SkillWindow(long fromEpoch, long toEpoch, long excludedMatchId) {
  private static final long NO_EXCLUDED_MATCH = -1;

  /** The last {@code months} months up to and including {@code now}, no match left out. */
  public static SkillWindow lastMonths(Instant now, int months) {
    long from = now.atZone(ZoneOffset.UTC).minusMonths(months).toEpochSecond();
    return new SkillWindow(from, now.getEpochSecond() + 1, NO_EXCLUDED_MATCH);
  }
}
