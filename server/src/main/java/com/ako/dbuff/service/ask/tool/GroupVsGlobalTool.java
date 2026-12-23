package com.ako.dbuff.service.ask.tool;

import com.ako.dbuff.service.ask.AskContext;
import com.ako.dbuff.service.discord.command.PlayerReferenceResolver.ResolvedPlayer;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillStatProperties;
import com.ako.dbuff.service.windrun.GlobalSkillCatalog;
import com.ako.dbuff.service.windrun.GlobalSkillStats;
import com.ako.dbuff.service.windrun.GlobalSnapshot;
import com.ako.dbuff.service.windrun.GroupSkillComparison;
import com.ako.dbuff.service.windrun.GroupSkillComparison.Kind;
import com.ako.dbuff.service.windrun.GroupSkillComparison.Result;
import com.ako.dbuff.service.windrun.GroupSkillComparison.Row;
import com.ako.dbuff.service.windrun.GroupSkillComparison.Sort;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class GroupVsGlobalTool implements AskTool {

  private static final int DEFAULT_MIN_GAMES = 3;
  private static final int DEFAULT_LIMIT = 10;

  private final GlobalSkillStats stats;
  private final GroupSkillComparison comparison;
  private final AskConstantNames constantNames;
  private final AskToolArgs args;
  private final SkillStatProperties properties;

  /** The group's figures next to the worldwide ones; {@code groupMonths} is the group's window. */
  public record GroupFigures(
      String source,
      String patch,
      String dumpDate,
      List<String> players,
      int groupMonths,
      List<Row> rows,
      int belowMinGames,
      int withoutGlobal) {}

  @Override
  public String name() {
    return "group_vs_global_skills";
  }

  @Override
  public String description() {
    return "Compares the skills (kind skills) or the skill pairs held by one player in a game (kind"
        + " pairs) of the focus group, or of the named players, with the worldwide figures of a"
        + " windrun.io dump. Counts are this group's Ability Draft games of the last months; the"
        + " dump covers one patch. Each row has the group's games and win rate, the global win rate,"
        + " the difference in points and a verdict: only ABOVE and BELOW say better or worse,"
        + " NOT_CLEAR means too few games to tell. A pair missing from the dump shows the global"
        + " win rates of its two skills, which is context, not a pair figure. skills filters to"
        + " one or two skills (pairs: pairs holding all of them). sort: games, above_global or"
        + " below_global. min_games 1 to 1000, default 3; limit 1 to 25, default 10.";
  }

  @Override
  public Map<String, Object> inputSchema() {
    return Map.of(
        "type",
        "object",
        "properties",
        Map.of(
            "kind",
            Map.of("type", "string", "enum", List.of("skills", "pairs")),
            "players",
            Map.of(
                "type",
                "array",
                "items",
                Map.of("type", "string"),
                "description",
                "Player names; empty means the whole focus group together. For \"me\" give the"
                    + " asker's name"),
            "skills",
            Map.of(
                "type",
                "array",
                "items",
                Map.of("type", "string"),
                "description",
                "One or two skill names to keep; empty means all"),
            "min_games",
            Map.of(
                "type",
                "integer",
                "description",
                "Fewest group games for a row, 1 to 1000, default 3"),
            "sort",
            Map.of(
                "type",
                "string",
                "enum",
                List.of("games", "above_global", "below_global"),
                "description",
                "games (default), or the largest difference first; rows without a global figure"
                    + " are left out of the difference orders"),
            "limit",
            Map.of("type", "integer", "description", "Rows, 1 to 25, default 10")),
        "required",
        List.of("kind"),
        "additionalProperties",
        false);
  }

  @Override
  public Object call(JsonNode input, AskContext ctx) {
    Kind kind = kind(input);
    Sort sort = sort(input);
    int minGames = args.optionalInt(input, "min_games", 1, 1000).orElse(DEFAULT_MIN_GAMES);
    int limit = args.optionalInt(input, "limit", 1, 25).orElse(DEFAULT_LIMIT);
    Set<Long> skills = skills(input);
    List<ResolvedPlayer> players = players(input, ctx);
    GlobalSnapshot snapshot =
        stats.snapshot().orElseThrow(() -> new AskToolException(GlobalSkillCatalog.NO_DUMP));
    Result result =
        comparison.compare(
            new GroupSkillComparison.Request(
                kind,
                players.stream().map(ResolvedPlayer::accountId).toList(),
                skills,
                minGames,
                sort,
                limit));
    return new GroupFigures(
        "windrun.io",
        snapshot.patch(),
        snapshot.snapshotDate().toString(),
        players.stream().map(ResolvedPlayer::name).toList(),
        properties.getWindowMonths(),
        result.rows(),
        result.belowMinGames(),
        result.withoutGlobal());
  }

  private static Kind kind(JsonNode input) {
    return switch (text(input, "kind")) {
      case "skills" -> Kind.SKILLS;
      case "pairs" -> Kind.PAIRS;
      default -> throw new AskToolException("kind must be one of skills, pairs");
    };
  }

  private static Sort sort(JsonNode input) {
    return switch (text(input, "sort")) {
      case "", "games" -> Sort.GAMES;
      case "above_global" -> Sort.ABOVE_GLOBAL;
      case "below_global" -> Sort.BELOW_GLOBAL;
      default ->
          throw new AskToolException("sort must be one of games, above_global, below_global");
    };
  }

  private static String text(JsonNode input, String field) {
    JsonNode node = input == null ? null : input.get(field);
    return node == null || node.isNull() ? "" : node.asText().trim().toLowerCase(Locale.ROOT);
  }

  private Set<Long> skills(JsonNode input) {
    if (args.stringSet(input, "skills").isEmpty()) {
      return Set.of();
    }
    List<Long> ids = constantNames.abilities(input, "skills");
    if (ids.size() > 2) {
      throw new AskToolException("skills takes one or two skill names");
    }
    return Set.copyOf(ids);
  }

  private List<ResolvedPlayer> players(JsonNode input, AskContext ctx) {
    if (args.stringSet(input, "players").isEmpty()) {
      if (ctx.focusGroup().isEmpty()) {
        throw new AskToolException("The focus group is empty, so there is nobody to count");
      }
      return ctx.focusGroup();
    }
    return args.players(input, "players", ctx);
  }
}
