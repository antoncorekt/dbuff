package com.ako.dbuff.service.discord.command;

import org.springframework.stereotype.Component;

/**
 * Links to windrun.io, which counts every Ability Draft game, for a hero or a skill. Its ability
 * page also lists the skill's pairs. Ids are Valve ids, the same as ours. The angle brackets keep
 * Discord from adding a preview.
 */
@Component
public class WindrunLinks {
  private static final String BASE_URL = "https://windrun.io";

  public String hero(long heroId) {
    return line("windrun.io", BASE_URL + "/heroes/" + heroId);
  }

  public String skill(long skillId) {
    return line("windrun.io", BASE_URL + "/abilities/" + skillId);
  }

  public String pairsOf(long skillId, String skillName) {
    return line(skillName + " pairs on windrun.io", BASE_URL + "/abilities/" + skillId);
  }

  private static String line(String label, String url) {
    return "All Ability Draft games: [" + label + "](<" + url + ">)";
  }
}
