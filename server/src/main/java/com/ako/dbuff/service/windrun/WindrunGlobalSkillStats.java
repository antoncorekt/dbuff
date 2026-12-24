package com.ako.dbuff.service.windrun;

import com.ako.dbuff.dao.model.WindrunSnapshotDomain;
import com.ako.dbuff.dao.model.WindrunStatDomain;
import com.ako.dbuff.dao.repo.WindrunSnapshotRepository;
import com.ako.dbuff.dao.repo.WindrunStatRepository;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillStatKind;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillStatMath;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class WindrunGlobalSkillStats implements GlobalSkillStats, GlobalSkillCatalog {
  private final WindrunSnapshotRepository snapshots;
  private final WindrunStatRepository stats;

  @Override
  public Optional<GlobalSnapshot> snapshot() {
    return snapshots.findFirstByOrderByIdDesc().map(WindrunGlobalSkillStats::toSnapshot);
  }

  @Override
  public Optional<GlobalSkillStat> hero(long heroId) {
    return stats
        .findByKindAndFirstIdAndSecondIdIsNull(SkillStatKind.HERO, heroId)
        .map(WindrunGlobalSkillStats::toStat);
  }

  @Override
  public Optional<GlobalSkillStat> skill(long skillId) {
    return stats
        .findByKindAndFirstIdAndSecondIdIsNull(SkillStatKind.SKILL, skillId)
        .map(WindrunGlobalSkillStats::toStat);
  }

  @Override
  public Optional<GlobalSkillStat> pair(long first, long second) {
    return stats
        .findByKindAndFirstIdAndSecondId(
            SkillStatKind.SKILL_PAIR, Math.min(first, second), Math.max(first, second))
        .map(WindrunGlobalSkillStats::toStat);
  }

  @Override
  public List<GlobalSkillStat> bestPartners(long skillId, int limit) {
    return stats.findPairsHolding(SkillStatKind.SKILL_PAIR, skillId).stream()
        .sorted(
            Comparator.comparingDouble(
                    (WindrunStatDomain d) ->
                        SkillStatMath.wilsonLowerBound(d.getWins(), d.getGames()))
                .reversed()
                .thenComparing(Comparator.comparingLong(WindrunStatDomain::getGames).reversed())
                .thenComparingLong(d -> partnerOf(d, skillId)))
        .limit(Math.max(0, limit))
        .map(WindrunGlobalSkillStats::toStat)
        .toList();
  }

  @Override
  public List<GlobalSkillStat> all(SkillStatKind kind) {
    return stats.findByKind(kind).stream().map(WindrunGlobalSkillStats::toStat).toList();
  }

  private static long partnerOf(WindrunStatDomain pair, long skillId) {
    return pair.getFirstId() == skillId ? pair.getSecondId() : pair.getFirstId();
  }

  private static GlobalSnapshot toSnapshot(WindrunSnapshotDomain d) {
    return new GlobalSnapshot(d.getPatch(), d.getSnapshotDate(), d.getTopPairsPerSkill());
  }

  private static GlobalSkillStat toStat(WindrunStatDomain d) {
    return new GlobalSkillStat(
        d.getFirstId(), d.getSecondId(), d.getGames(), d.getWins(), d.getAvgPickPosition());
  }
}
