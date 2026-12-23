package com.ako.dbuff.service.windrun;

import java.util.List;
import java.util.Optional;

/** Global Ability Draft figures of heroes, skills and skill pairs, from an outside source. */
public interface GlobalSkillStats {
  Optional<GlobalSnapshot> snapshot();

  Optional<GlobalSkillStat> hero(long heroId);

  Optional<GlobalSkillStat> skill(long skillId);

  /** The pair of two skills; the order of the arguments does not matter. */
  Optional<GlobalSkillStat> pair(long first, long second);

  /** The stored pairs that hold the skill, best first, at most {@code limit}. */
  List<GlobalSkillStat> bestPartners(long skillId, int limit);
}
