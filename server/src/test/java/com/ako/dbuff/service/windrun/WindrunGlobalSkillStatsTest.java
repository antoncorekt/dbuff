package com.ako.dbuff.service.windrun;

import com.ako.dbuff.dao.model.WindrunSnapshotDomain;
import com.ako.dbuff.dao.model.WindrunStatDomain;
import com.ako.dbuff.dao.repo.WindrunSnapshotRepository;
import com.ako.dbuff.dao.repo.WindrunStatRepository;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillStatKind;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class WindrunGlobalSkillStatsTest {
  private final WindrunSnapshotRepository snapshots = mock(WindrunSnapshotRepository.class);
  private final WindrunStatRepository stats = mock(WindrunStatRepository.class);
  private final WindrunGlobalSkillStats reader = new WindrunGlobalSkillStats(snapshots, stats);

  @Test
  void noSnapshotRowGivesEmpty() {
    when(snapshots.findFirstByOrderByIdDesc()).thenReturn(Optional.empty());

    assertThat(reader.snapshot()).isEmpty();
  }

  @Test
  void snapshotCarriesPatchDateAndRule() {
    when(snapshots.findFirstByOrderByIdDesc())
        .thenReturn(
            Optional.of(
                WindrunSnapshotDomain.builder()
                    .patch("7.42")
                    .snapshotDate(LocalDate.of(2026, 12, 23))
                    .topPairsPerSkill(10)
                    .build()));

    assertThat(reader.snapshot())
        .contains(new GlobalSnapshot("7.42", LocalDate.of(2026, 12, 23), 10));
  }

  @Test
  void heroAndSkillAreLookedUpByKind() {
    when(stats.findByKindAndFirstIdAndSecondIdIsNull(SkillStatKind.HERO, 2L))
        .thenReturn(Optional.of(stat(SkillStatKind.HERO, 2, null, 400, 210)));
    when(stats.findByKindAndFirstIdAndSecondIdIsNull(SkillStatKind.SKILL, 5000L))
        .thenReturn(Optional.of(stat(SkillStatKind.SKILL, 5000, null, 900, 500)));

    assertThat(reader.hero(2)).contains(new GlobalSkillStat(2, null, 400, 210));
    assertThat(reader.skill(5000)).contains(new GlobalSkillStat(5000, null, 900, 500));
    assertThat(reader.hero(3)).isEmpty();
    assertThat(reader.skill(1)).isEmpty();
  }

  @Test
  void pairIsTheSameInBothOrders() {
    when(stats.findByKindAndFirstIdAndSecondId(SkillStatKind.SKILL_PAIR, 10L, 20L))
        .thenReturn(Optional.of(stat(SkillStatKind.SKILL_PAIR, 10, 20L, 300, 180)));

    var expected = new GlobalSkillStat(10, 20L, 300, 180);
    assertThat(reader.pair(10, 20)).contains(expected);
    assertThat(reader.pair(20, 10)).contains(expected);
    assertThat(reader.pair(10, 30)).isEmpty();
  }

  @Test
  void bestPartnersRankByWilsonThenGamesThenLowerPartner() {
    when(stats.findPairsHolding(SkillStatKind.SKILL_PAIR, 50L))
        .thenReturn(
            List.of(
                stat(SkillStatKind.SKILL_PAIR, 50, 90L, 1000, 600),
                stat(SkillStatKind.SKILL_PAIR, 10, 50L, 100, 90),
                stat(SkillStatKind.SKILL_PAIR, 50, 70L, 200, 120),
                stat(SkillStatKind.SKILL_PAIR, 50, 60L, 200, 120),
                stat(SkillStatKind.SKILL_PAIR, 40, 50L, 400, 240)));

    List<GlobalSkillStat> best = reader.bestPartners(50, 10);

    assertThat(best)
        .extracting(s -> s.firstId() == 50 ? s.secondId() : s.firstId())
        .containsExactly(10L, 90L, 40L, 60L, 70L);
  }

  @Test
  void bestPartnersHonoursTheLimit() {
    when(stats.findPairsHolding(eq(SkillStatKind.SKILL_PAIR), anyLong()))
        .thenReturn(
            List.of(
                stat(SkillStatKind.SKILL_PAIR, 1, 2L, 100, 70),
                stat(SkillStatKind.SKILL_PAIR, 1, 3L, 100, 60),
                stat(SkillStatKind.SKILL_PAIR, 1, 4L, 100, 50)));

    assertThat(reader.bestPartners(1, 2)).hasSize(2);
    assertThat(reader.bestPartners(1, 0)).isEmpty();
  }

  @Test
  void pickPositionIsMappedAndStaysNullWhenUnknown() {
    WindrunStatDomain known = stat(SkillStatKind.SKILL, 5000, null, 900, 500);
    known.setAvgPickPosition(4.1);
    when(stats.findByKind(SkillStatKind.SKILL))
        .thenReturn(List.of(known, stat(SkillStatKind.SKILL, 5001, null, 100, 50)));

    assertThat(reader.all(SkillStatKind.SKILL))
        .extracting(GlobalSkillStat::avgPickPosition)
        .containsExactly(4.1, null);
  }

  private static WindrunStatDomain stat(
      SkillStatKind kind, long first, Long second, long games, long wins) {
    return WindrunStatDomain.builder()
        .kind(kind)
        .firstId(first)
        .secondId(second)
        .games(games)
        .wins(wins)
        .build();
  }

  @Test
  void allReturnsEveryRowOfTheKind() {
    when(stats.findByKind(SkillStatKind.SKILL_PAIR))
        .thenReturn(
            List.of(
                stat(SkillStatKind.SKILL_PAIR, 3, 7L, 100, 55),
                stat(SkillStatKind.SKILL_PAIR, 4, 9L, 80, 30)));

    assertThat(reader.all(SkillStatKind.SKILL_PAIR))
        .containsExactly(new GlobalSkillStat(3, 7L, 100, 55), new GlobalSkillStat(4, 9L, 80, 30));
    assertThat(reader.all(SkillStatKind.SKILL)).isEmpty();
  }
}
