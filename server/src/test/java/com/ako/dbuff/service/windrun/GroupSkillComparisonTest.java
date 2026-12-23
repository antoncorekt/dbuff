package com.ako.dbuff.service.windrun;

import com.ako.dbuff.dao.repo.SkillCountRepository;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillCounts;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillPair;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillStatKind;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillStatNames;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillStatProperties;
import com.ako.dbuff.service.windrun.GroupSkillComparison.Kind;
import com.ako.dbuff.service.windrun.GroupSkillComparison.Request;
import com.ako.dbuff.service.windrun.GroupSkillComparison.Result;
import com.ako.dbuff.service.windrun.GroupSkillComparison.Row;
import com.ako.dbuff.service.windrun.GroupSkillComparison.Sort;
import com.ako.dbuff.service.windrun.GroupSkillComparison.Verdict;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GroupSkillComparisonTest {

  private static final Instant NOW = Instant.parse("2026-12-23T10:00:00Z");
  private static final List<Long> PLAYERS = List.of(7L);

  private SkillCountRepository counts;
  private GlobalSkillCatalog catalog;
  private GroupSkillComparison comparison;

  @BeforeEach
  void setUp() {
    counts = mock(SkillCountRepository.class);
    catalog = mock(GlobalSkillCatalog.class);
    SkillStatNames names =
        new SkillStatNames() {
          @Override
          public String hero(long heroId) {
            return "Hero " + heroId;
          }

          @Override
          public String skill(long id) {
            return "S" + id;
          }
        };
    comparison =
        new GroupSkillComparison(
            counts, catalog, names, new SkillStatProperties(), Clock.fixed(NOW, ZoneOffset.UTC));
    when(catalog.all(SkillStatKind.SKILL)).thenReturn(List.of());
    when(catalog.all(SkillStatKind.SKILL_PAIR)).thenReturn(List.of());
  }

  private static GlobalSkillStat single(long id, long games, long wins) {
    return new GlobalSkillStat(id, null, games, wins);
  }

  private Result skills(int minGames, Sort sort, int limit, Long... only) {
    return comparison.compare(
        new Request(Kind.SKILLS, PLAYERS, Set.of(only), minGames, sort, limit));
  }

  private Result pairs(int minGames, Sort sort, int limit, Long... holding) {
    return comparison.compare(
        new Request(Kind.PAIRS, PLAYERS, Set.of(holding), minGames, sort, limit));
  }

  @Test
  void verdictIsAboveBelowOrNotClearFromTheWilsonInterval() {
    when(counts.heldSkills(any(), any()))
        .thenReturn(
            Map.of(
                1L, new SkillCounts(40, 30),
                2L, new SkillCounts(40, 10),
                3L, new SkillCounts(4, 3)));
    when(catalog.all(SkillStatKind.SKILL))
        .thenReturn(List.of(single(1, 1000, 500), single(2, 1000, 500), single(3, 1000, 500)));

    Result result = skills(1, Sort.GAMES, 10);

    assertThat(result.rows())
        .extracting(Row::name, Row::verdict)
        .containsExactlyInAnyOrder(
            org.assertj.core.groups.Tuple.tuple("S1", Verdict.ABOVE),
            org.assertj.core.groups.Tuple.tuple("S2", Verdict.BELOW),
            org.assertj.core.groups.Tuple.tuple("S3", Verdict.NOT_CLEAR));
  }

  @Test
  void aRowHoldsTheFiguresOfBothSidesAndTheDifferenceInPoints() {
    when(counts.heldSkills(any(), any())).thenReturn(Map.of(1L, new SkillCounts(40, 30)));
    when(catalog.all(SkillStatKind.SKILL)).thenReturn(List.of(single(1, 2000, 1000)));

    Row row = skills(1, Sort.GAMES, 10).rows().get(0);

    assertThat(row.groupGames()).isEqualTo(40);
    assertThat(row.groupWins()).isEqualTo(30);
    assertThat(row.groupWinRate()).isEqualTo(0.75);
    assertThat(row.globalGames()).isEqualTo(2000);
    assertThat(row.globalWinRate()).isEqualTo(0.5);
    assertThat(row.differencePoints()).isEqualTo(25.0);
    assertThat(row.firstSkillGlobalWinRate()).isNull();
  }

  @Test
  void aSkillNotInTheDumpHasNoVerdictAndIsCounted() {
    when(counts.heldSkills(any(), any())).thenReturn(Map.of(9L, new SkillCounts(10, 5)));

    Result result = skills(1, Sort.GAMES, 10);

    assertThat(result.rows()).hasSize(1);
    assertThat(result.rows().get(0).verdict()).isEqualTo(Verdict.NO_GLOBAL_FIGURE);
    assertThat(result.rows().get(0).globalWinRate()).isNull();
    assertThat(result.rows().get(0).differencePoints()).isNull();
    assertThat(result.withoutGlobal()).isEqualTo(1);
  }

  @Test
  void aPairNotInTheDumpShowsTheGlobalRatesOfItsTwoSkillsWithoutAVerdict() {
    when(counts.heldPairs(any(), any()))
        .thenReturn(Map.of(SkillPair.of(2, 1), new SkillCounts(10, 6)));
    when(catalog.all(SkillStatKind.SKILL))
        .thenReturn(List.of(single(1, 100, 60), single(2, 200, 100)));

    Result result = pairs(1, Sort.GAMES, 10);

    Row row = result.rows().get(0);
    assertThat(row.name()).isEqualTo("S1 with S2");
    assertThat(row.verdict()).isEqualTo(Verdict.NO_GLOBAL_FIGURE);
    assertThat(row.globalWinRate()).isNull();
    assertThat(row.firstSkillGlobalWinRate()).isEqualTo(0.6);
    assertThat(row.secondSkillGlobalWinRate()).isEqualTo(0.5);
    assertThat(result.withoutGlobal()).isEqualTo(1);
  }

  @Test
  void aPairInTheDumpIsComparedWithTheDumpPair() {
    when(counts.heldPairs(any(), any()))
        .thenReturn(Map.of(SkillPair.of(1, 2), new SkillCounts(40, 30)));
    when(catalog.all(SkillStatKind.SKILL_PAIR))
        .thenReturn(List.of(new GlobalSkillStat(1, 2L, 500, 250)));

    Row row = pairs(1, Sort.GAMES, 10).rows().get(0);

    assertThat(row.verdict()).isEqualTo(Verdict.ABOVE);
    assertThat(row.globalGames()).isEqualTo(500);
    assertThat(row.differencePoints()).isEqualTo(25.0);
  }

  @Test
  void minGamesLeavesRowsOutAndCountsThem() {
    when(counts.heldSkills(any(), any()))
        .thenReturn(Map.of(1L, new SkillCounts(5, 3), 2L, new SkillCounts(2, 1)));

    Result result = skills(3, Sort.GAMES, 10);

    assertThat(result.rows()).extracting(Row::name).containsExactly("S1");
    assertThat(result.belowMinGames()).isEqualTo(1);
  }

  @Test
  void gamesSortPutsMostGamesFirstAndLimitCuts() {
    when(counts.heldSkills(any(), any()))
        .thenReturn(
            Map.of(
                1L, new SkillCounts(5, 3), 2L, new SkillCounts(9, 3), 3L, new SkillCounts(7, 3)));

    assertThat(skills(1, Sort.GAMES, 10).rows())
        .extracting(Row::name)
        .containsExactly("S2", "S3", "S1");
    assertThat(skills(1, Sort.GAMES, 2).rows()).extracting(Row::name).containsExactly("S2", "S3");
  }

  @Test
  void differenceSortsAreOrderedAndDropRowsWithoutAGlobalFigure() {
    when(counts.heldSkills(any(), any()))
        .thenReturn(
            Map.of(
                1L, new SkillCounts(10, 7),
                2L, new SkillCounts(10, 4),
                3L, new SkillCounts(10, 5),
                4L, new SkillCounts(10, 5)));
    when(catalog.all(SkillStatKind.SKILL))
        .thenReturn(List.of(single(1, 100, 50), single(2, 100, 50), single(3, 100, 50)));

    Result above = skills(1, Sort.ABOVE_GLOBAL, 10);
    Result below = skills(1, Sort.BELOW_GLOBAL, 10);

    assertThat(above.rows()).extracting(Row::name).containsExactly("S1", "S3", "S2");
    assertThat(below.rows()).extracting(Row::name).containsExactly("S2", "S3", "S1");
    assertThat(above.withoutGlobal()).isEqualTo(1);
  }

  @Test
  void aSkillFilterKeepsOnlyThoseSkillsAndPairsHoldingAllOfThem() {
    when(counts.heldSkills(any(), any()))
        .thenReturn(Map.of(1L, new SkillCounts(5, 3), 2L, new SkillCounts(5, 3)));
    when(counts.heldPairs(any(), any()))
        .thenReturn(
            Map.of(
                SkillPair.of(1, 2), new SkillCounts(5, 3),
                SkillPair.of(1, 3), new SkillCounts(5, 3),
                SkillPair.of(2, 3), new SkillCounts(5, 3)));

    assertThat(skills(1, Sort.GAMES, 10, 2L).rows()).extracting(Row::name).containsExactly("S2");
    assertThat(pairs(1, Sort.GAMES, 10, 1L).rows())
        .extracting(Row::name)
        .containsExactlyInAnyOrder("S1 with S2", "S1 with S3");
    assertThat(pairs(1, Sort.GAMES, 10, 1L, 2L).rows())
        .extracting(Row::name)
        .containsExactly("S1 with S2");
  }

  @Test
  void atMostThreeReadsAndNoneForAnEmptyGroup() {
    when(counts.heldPairs(any(), any()))
        .thenReturn(Map.of(SkillPair.of(1, 2), new SkillCounts(5, 3)));

    pairs(1, Sort.GAMES, 10);

    verify(counts, times(1)).heldPairs(any(), any());
    verify(catalog, times(1)).all(SkillStatKind.SKILL_PAIR);
    verify(catalog, times(1)).all(SkillStatKind.SKILL);

    when(counts.heldSkills(any(), any())).thenReturn(Map.of());
    skills(1, Sort.GAMES, 10);
    verify(catalog, never()).all(SkillStatKind.HERO);
    verify(catalog, times(1)).all(SkillStatKind.SKILL);
  }
}
