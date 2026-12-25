package com.ako.dbuff.service.draft.advice;

import com.ako.dbuff.service.replay.analysis.skillstat.SkillCounts;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillPair;
import com.ako.dbuff.service.windrun.GlobalSkillStat;
import java.util.Map;

/**
 * The figures the advice is made of: the global ones of the Windrun dump by hero id, skill id, pair
 * and hero with skill, and each focus player's own games per skill by account id. A key that is
 * absent was never counted.
 */
public record DraftFigures(
    Map<Long, GlobalSkillStat> skills,
    Map<Long, GlobalSkillStat> heroes,
    Map<SkillPair, GlobalSkillStat> pairs,
    Map<HeroSkill, GlobalSkillStat> heroSkills,
    Map<Long, Map<Long, SkillCounts>> playerSkills) {

  public record HeroSkill(long heroId, long skillId) {}

  public DraftFigures {
    skills = Map.copyOf(skills);
    heroes = Map.copyOf(heroes);
    pairs = Map.copyOf(pairs);
    heroSkills = Map.copyOf(heroSkills);
    playerSkills = Map.copyOf(playerSkills);
  }
}
