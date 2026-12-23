package com.ako.dbuff.service.windrun;

import com.ako.dbuff.dao.repo.SkillCountRepository;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillCounts;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillPair;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillStatKind;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillStatMath;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillStatNames;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillStatProperties;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillWindow;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Puts the skills and skill pairs of some players next to the worldwide figures of the stored
 * Windrun dump. It reads the group's counts once, then the Windrun rows of the kind (and, for
 * pairs, of single skills), never one read per row. The verdict is decided here, from the 95%
 * Wilson interval of the group's win rate.
 */
@Service
public class GroupSkillComparison {

  public enum Kind {
    SKILLS,
    PAIRS
  }

  public enum Sort {
    GAMES,
    ABOVE_GLOBAL,
    BELOW_GLOBAL
  }

  public enum Verdict {
    ABOVE,
    BELOW,
    NOT_CLEAR,
    NO_GLOBAL_FIGURE
  }

  /**
   * @param skills only these skills for {@code SKILLS}; for {@code PAIRS} only pairs holding all of
   *     them; empty means no filter
   * @param minGames fewest group games a row needs
   */
  public record Request(
      Kind kind,
      Collection<Long> playerIds,
      Set<Long> skills,
      int minGames,
      Sort sort,
      int limit) {}

  /** {@code differencePoints} is group minus global, in percentage points, one decimal. */
  public record Row(
      String name,
      long groupGames,
      long groupWins,
      double groupWinRate,
      Long globalGames,
      Double globalWinRate,
      Double differencePoints,
      Verdict verdict,
      Double firstSkillGlobalWinRate,
      Double secondSkillGlobalWinRate) {}

  /**
   * @param belowMinGames rows left out for too few group games
   * @param withoutGlobal rows with enough games that the dump does not hold
   */
  public record Result(List<Row> rows, int belowMinGames, int withoutGlobal) {}

  private record Candidate(
      String name,
      SkillCounts group,
      GlobalSkillStat global,
      GlobalSkillStat first,
      GlobalSkillStat second) {}

  private final SkillCountRepository counts;
  private final GlobalSkillCatalog catalog;
  private final SkillStatNames names;
  private final SkillStatProperties properties;
  private final Clock clock;

  @Autowired
  public GroupSkillComparison(
      SkillCountRepository counts,
      GlobalSkillCatalog catalog,
      SkillStatNames names,
      SkillStatProperties properties) {
    this(counts, catalog, names, properties, Clock.systemUTC());
  }

  GroupSkillComparison(
      SkillCountRepository counts,
      GlobalSkillCatalog catalog,
      SkillStatNames names,
      SkillStatProperties properties,
      Clock clock) {
    this.counts = counts;
    this.catalog = catalog;
    this.names = names;
    this.properties = properties;
    this.clock = clock;
  }

  public Result compare(Request request) {
    SkillWindow window = SkillWindow.lastMonths(clock.instant(), properties.getWindowMonths());
    List<Candidate> candidates =
        request.kind() == Kind.SKILLS ? skills(request, window) : pairs(request, window);
    return finish(request, candidates);
  }

  private List<Candidate> skills(Request request, SkillWindow window) {
    Map<Long, SkillCounts> held = new HashMap<>(counts.heldSkills(request.playerIds(), window));
    held.keySet().removeIf(id -> !request.skills().isEmpty() && !request.skills().contains(id));
    if (held.isEmpty()) {
      return List.of();
    }
    Map<Long, GlobalSkillStat> global = bySkill(catalog.all(SkillStatKind.SKILL));
    return held.entrySet().stream()
        .map(
            e ->
                new Candidate(
                    names.skill(e.getKey()), e.getValue(), global.get(e.getKey()), null, null))
        .toList();
  }

  private List<Candidate> pairs(Request request, SkillWindow window) {
    Map<SkillPair, SkillCounts> held = new HashMap<>(counts.heldPairs(request.playerIds(), window));
    held.keySet()
        .removeIf(
            pair ->
                !request.skills().stream().allMatch(s -> pair.first() == s || pair.second() == s));
    if (held.isEmpty()) {
      return List.of();
    }
    Map<SkillPair, GlobalSkillStat> pairs =
        catalog.all(SkillStatKind.SKILL_PAIR).stream()
            .collect(
                Collectors.toMap(
                    s -> SkillPair.of(s.firstId(), s.secondId()),
                    Function.identity(),
                    (a, b) -> a));
    Map<Long, GlobalSkillStat> singles = bySkill(catalog.all(SkillStatKind.SKILL));
    List<Candidate> result = new ArrayList<>();
    held.forEach(
        (pair, group) ->
            result.add(
                new Candidate(
                    names.skill(pair.first()) + " with " + names.skill(pair.second()),
                    group,
                    pairs.get(pair),
                    singles.get(pair.first()),
                    singles.get(pair.second()))));
    return result;
  }

  private static Map<Long, GlobalSkillStat> bySkill(List<GlobalSkillStat> rows) {
    Map<Long, GlobalSkillStat> result = new HashMap<>();
    rows.forEach(row -> result.putIfAbsent(row.firstId(), row));
    return result;
  }

  private Result finish(Request request, List<Candidate> candidates) {
    List<Row> enough =
        candidates.stream()
            .filter(c -> c.group().games() >= request.minGames())
            .map(GroupSkillComparison::row)
            .toList();
    int belowMin = candidates.size() - enough.size();
    int withoutGlobal = (int) enough.stream().filter(r -> r.globalWinRate() == null).count();
    List<Row> rows =
        enough.stream()
            .filter(r -> request.sort() == Sort.GAMES || r.differencePoints() != null)
            .sorted(order(request.sort()))
            .limit(request.limit())
            .toList();
    return new Result(rows, belowMin, withoutGlobal);
  }

  private static Comparator<Row> order(Sort sort) {
    Comparator<Row> byGames =
        Comparator.comparingLong(Row::groupGames)
            .reversed()
            .thenComparing(Row::name, Comparator.naturalOrder());
    return switch (sort) {
      case GAMES -> byGames;
      case ABOVE_GLOBAL ->
          Comparator.comparing(Row::differencePoints, Comparator.reverseOrder())
              .thenComparing(byGames);
      case BELOW_GLOBAL ->
          Comparator.comparing(Row::differencePoints, Comparator.naturalOrder())
              .thenComparing(byGames);
    };
  }

  private static Row row(Candidate c) {
    long games = c.group().games();
    long wins = c.group().wins();
    double rate = games == 0 ? 0 : (double) wins / games;
    Double globalRate = rate(c.global());
    Double difference = globalRate == null ? null : Math.round((rate - globalRate) * 1000) / 10.0;
    return new Row(
        c.name(),
        games,
        wins,
        rate,
        globalRate == null ? null : c.global().games(),
        globalRate,
        difference,
        verdict(wins, games, globalRate),
        rate(c.first()),
        rate(c.second()));
  }

  private static Verdict verdict(long wins, long games, Double globalRate) {
    if (globalRate == null) {
      return Verdict.NO_GLOBAL_FIGURE;
    }
    double lower = SkillStatMath.wilsonLowerBound(wins, games);
    double upper = 1 - SkillStatMath.wilsonLowerBound(games - wins, games);
    if (globalRate < lower) {
      return Verdict.ABOVE;
    }
    return globalRate > upper ? Verdict.BELOW : Verdict.NOT_CLEAR;
  }

  private static Double rate(GlobalSkillStat stat) {
    return stat == null || stat.games() == 0 ? null : (double) stat.wins() / stat.games();
  }
}
