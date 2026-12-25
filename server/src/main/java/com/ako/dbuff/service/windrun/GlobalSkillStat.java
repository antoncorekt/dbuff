package com.ako.dbuff.service.windrun;

/** {@code avgPickPosition} is null when unknown. */
public record GlobalSkillStat(
    long firstId, Long secondId, long games, long wins, Double avgPickPosition) {

  public GlobalSkillStat(long firstId, Long secondId, long games, long wins) {
    this(firstId, secondId, games, wins, null);
  }
}
