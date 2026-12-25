package com.ako.dbuff.service.draft.advice;

import com.ako.dbuff.dao.repo.SkillCountRepository;
import com.ako.dbuff.service.draft.DraftState;
import com.ako.dbuff.service.draft.DraftState.Player;
import com.ako.dbuff.service.draft.DraftState.PoolCell;
import com.ako.dbuff.service.draft.DraftState.Recognised;
import com.ako.dbuff.service.draft.DraftState.Unrecognised;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillCounts;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillPair;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillStatKind;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillStatProperties;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillWindow;
import com.ako.dbuff.service.windrun.GlobalSkillCatalog;
import com.ako.dbuff.service.windrun.GlobalSkillStat;
import com.ako.dbuff.service.windrun.GlobalSkillStats;
import com.ako.dbuff.service.windrun.GlobalSnapshot;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Gathers the figures of one draft: the whole Windrun dump and, for each player with an account id,
 * what he did with each skill in the months the skill statistics look back.
 */
@Component
public class DraftFiguresLoader {
  // Without more positions than this the others' picks would be guesses.
  private static final int MAX_PERCENT_WITHOUT_POSITION = 10;

  public sealed interface Loaded {}

  public record Ready(DraftFigures figures, GlobalSnapshot snapshot) implements Loaded {}

  public record Unavailable(Missing missing) implements Loaded {}

  public enum Missing {
    NO_DUMP,
    NO_PICK_POSITIONS
  }

  private final GlobalSkillStats stats;
  private final GlobalSkillCatalog catalog;
  private final SkillCountRepository counts;
  private final SkillStatProperties skillStats;
  private final Clock clock;

  @Autowired
  public DraftFiguresLoader(
      GlobalSkillStats stats,
      GlobalSkillCatalog catalog,
      SkillCountRepository counts,
      SkillStatProperties skillStats) {
    this(stats, catalog, counts, skillStats, Clock.systemUTC());
  }

  DraftFiguresLoader(
      GlobalSkillStats stats,
      GlobalSkillCatalog catalog,
      SkillCountRepository counts,
      SkillStatProperties skillStats,
      Clock clock) {
    this.stats = stats;
    this.catalog = catalog;
    this.counts = counts;
    this.skillStats = skillStats;
    this.clock = clock;
  }

  public Loaded load(DraftState state) {
    Optional<GlobalSnapshot> snapshot = stats.snapshot();
    if (snapshot.isEmpty()) {
      return new Unavailable(Missing.NO_DUMP);
    }
    Map<Long, GlobalSkillStat> skills = byKey(SkillStatKind.SKILL, GlobalSkillStat::firstId);
    if (lacksPositions(state.pool(), skills)) {
      return new Unavailable(Missing.NO_PICK_POSITIONS);
    }
    DraftFigures figures =
        new DraftFigures(
            skills,
            byKey(SkillStatKind.HERO, GlobalSkillStat::firstId),
            byKey(SkillStatKind.SKILL_PAIR, s -> SkillPair.of(s.firstId(), s.secondId())),
            byKey(
                SkillStatKind.HERO_SKILL,
                s -> new DraftFigures.HeroSkill(s.firstId(), s.secondId())),
            playerSkills(state.players()));
    return new Ready(figures, snapshot.get());
  }

  private <K> Map<K, GlobalSkillStat> byKey(SkillStatKind kind, Function<GlobalSkillStat, K> key) {
    return catalog.all(kind).stream().collect(Collectors.toMap(key, Function.identity()));
  }

  private static boolean lacksPositions(List<PoolCell> pool, Map<Long, GlobalSkillStat> skills) {
    int known = 0;
    int without = 0;
    for (PoolCell cell : pool) {
      switch (cell) {
        case Recognised recognised -> {
          known++;
          GlobalSkillStat stat = skills.get(recognised.skillId());
          without += stat == null || stat.avgPickPosition() == null ? 1 : 0;
        }
        case Unrecognised unrecognised -> {}
      }
    }
    return without * 100 > known * MAX_PERCENT_WITHOUT_POSITION;
  }

  private Map<Long, Map<Long, SkillCounts>> playerSkills(List<Player> players) {
    SkillWindow window = SkillWindow.lastMonths(clock.instant(), skillStats.getWindowMonths());
    Map<Long, Map<Long, SkillCounts>> result = new HashMap<>();
    for (Player player : players) {
      player
          .account()
          .ifPresent(account -> result.put(account, counts.heldSkills(List.of(account), window)));
    }
    return result;
  }
}
