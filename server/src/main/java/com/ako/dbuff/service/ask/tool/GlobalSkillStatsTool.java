package com.ako.dbuff.service.ask.tool;

import com.ako.dbuff.service.ask.AskContext;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillStatNames;
import com.ako.dbuff.service.windrun.GlobalSkillStat;
import com.ako.dbuff.service.windrun.GlobalSkillStats;
import com.ako.dbuff.service.windrun.GlobalSnapshot;
import com.ako.dbuff.service.windrun.WindrunWording;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class GlobalSkillStatsTool implements AskTool {

  private static final String NOT_IN_DUMP = "not in the dump";
  private static final int DEFAULT_LIMIT = 5;

  private final GlobalSkillStats stats;
  private final AskConstantNames constantNames;
  private final SkillStatNames names;
  private final WindrunWording wording;
  private final AskToolArgs args;

  /** A name with its games, wins and win rate (0 to 1). */
  public record Figure(String name, long games, long wins, double winRate) {}

  /** The answer of every mode; {@code subject} is null when the dump does not hold it. */
  public record GlobalFigures(
      String source,
      String patch,
      String dumpDate,
      String scope,
      Figure subject,
      List<Figure> bestPartners,
      String note) {}

  @Override
  public String name() {
    return "global_skill_stats";
  }

  @Override
  public String description() {
    return "Worldwide Ability Draft figures of a hero, a skill or two skills together, from a"
        + " windrun.io dump: all Ability Draft games, not this group's games. mode hero: one hero."
        + " mode skill: one skill and its best partner skills (limit, 1 to 20, default 5). mode"
        + " pair: two different skills together. Windrun keeps only its most-picked pairs, so a"
        + " missing pair is not a weak pair. Names are display or internal names.";
  }

  @Override
  public Map<String, Object> inputSchema() {
    return Map.of(
        "type",
        "object",
        "properties",
        Map.of(
            "mode",
            Map.of("type", "string", "enum", List.of("hero", "skill", "pair")),
            "hero",
            Map.of("type", "string", "description", "Hero name, for mode hero"),
            "skill",
            Map.of("type", "string", "description", "Skill name, for mode skill"),
            "skills",
            Map.of(
                "type",
                "array",
                "items",
                Map.of("type", "string"),
                "description",
                "Exactly two different skill names, for mode pair"),
            "limit",
            Map.of(
                "type",
                "integer",
                "description",
                "Best partners listed in mode skill, 1 to 20, default 5")),
        "required",
        List.of("mode"),
        "additionalProperties",
        false);
  }

  @Override
  public Object call(JsonNode input, AskContext ctx) {
    JsonNode mode = input == null ? null : input.get("mode");
    String value = mode == null ? "" : mode.asText().toLowerCase(Locale.ROOT);
    return switch (value) {
      case "hero", "skill", "pair" -> answer(value, input);
      default -> throw new AskToolException("mode must be one of hero, skill, pair");
    };
  }

  private GlobalFigures answer(String mode, JsonNode input) {
    return switch (mode) {
      case "hero" -> hero(input);
      case "skill" -> skill(input);
      default -> pair(input);
    };
  }

  private GlobalFigures hero(JsonNode input) {
    long heroId = constantNames.hero(input, "hero");
    GlobalSnapshot snapshot = snapshot();
    Optional<GlobalSkillStat> stat = stats.hero(heroId);
    return result(
        snapshot,
        stat.map(s -> figure(names.hero(heroId), s)).orElse(null),
        List.of(),
        stat.isPresent() ? null : NOT_IN_DUMP);
  }

  private GlobalFigures skill(JsonNode input) {
    long skillId = constantNames.ability(input, "skill");
    int limit = args.optionalInt(input, "limit", 1, 20).orElse(DEFAULT_LIMIT);
    GlobalSnapshot snapshot = snapshot();
    Optional<GlobalSkillStat> stat = stats.skill(skillId);
    List<Figure> partners =
        stats.bestPartners(skillId, limit).stream()
            .map(p -> figure(names.skill(other(p, skillId)), p))
            .toList();
    return result(
        snapshot,
        stat.map(s -> figure(names.skill(skillId), s)).orElse(null),
        partners,
        stat.isPresent() ? null : NOT_IN_DUMP);
  }

  private GlobalFigures pair(JsonNode input) {
    List<Long> skills = constantNames.abilities(input, "skills");
    if (skills.size() != 2) {
      throw new AskToolException("mode pair needs exactly two different skills in skills");
    }
    GlobalSnapshot snapshot = snapshot();
    Optional<GlobalSkillStat> stat = stats.pair(skills.get(0), skills.get(1));
    String label = names.skill(skills.get(0)) + " with " + names.skill(skills.get(1));
    return result(
        snapshot,
        stat.map(s -> figure(label, s)).orElse(null),
        List.of(),
        stat.isPresent() ? null : wording.missingPair(snapshot));
  }

  private GlobalSnapshot snapshot() {
    return stats
        .snapshot()
        .orElseThrow(
            () ->
                new AskToolException("No Windrun dump is loaded, so there are no global figures"));
  }

  private static GlobalFigures result(
      GlobalSnapshot snapshot, Figure subject, List<Figure> partners, String note) {
    return new GlobalFigures(
        "windrun.io",
        snapshot.patch(),
        snapshot.snapshotDate().toString(),
        "all Ability Draft games worldwide, not this group's games",
        subject,
        partners,
        note);
  }

  private static Figure figure(String name, GlobalSkillStat stat) {
    double rate = stat.games() == 0 ? 0 : (double) stat.wins() / stat.games();
    return new Figure(name, stat.games(), stat.wins(), rate);
  }

  private static long other(GlobalSkillStat pair, long skillId) {
    return pair.firstId() == skillId ? pair.secondId() : pair.firstId();
  }
}
