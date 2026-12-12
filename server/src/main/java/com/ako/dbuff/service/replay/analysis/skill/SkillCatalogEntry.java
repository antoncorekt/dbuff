package com.ako.dbuff.service.replay.analysis.skill;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * One entry of {@code replay/skills.yaml}: a skill, the aspects that judge its casts, their numbers
 * and the game names they read.
 *
 * @param key the name stored with the rows
 * @param abilities the inflictor names of the skill in the combat log, e.g. {@code
 *     oracle_false_promise}
 * @param aspects the {@link SkillAspect} names that judge the skill
 * @param parameters the file's defaults with this entry's own values laid over them
 * @param names the modifier and attribute names of the skill, by the key an aspect reads
 */
public record SkillCatalogEntry(
    String key,
    List<String> abilities,
    List<String> aspects,
    Map<String, Double> parameters,
    Map<String, String> names) {

  public SkillCatalogEntry {
    names = names == null ? Map.of() : Map.copyOf(names);
  }

  public SkillCatalogEntry(
      String key, List<String> abilities, List<String> aspects, Map<String, Double> parameters) {
    this(key, abilities, aspects, parameters, Map.of());
  }

  public double parameter(String name, double fallback) {
    return parameters.getOrDefault(name, fallback);
  }

  public Optional<String> name(String key) {
    return Optional.ofNullable(names.get(key));
  }
}
