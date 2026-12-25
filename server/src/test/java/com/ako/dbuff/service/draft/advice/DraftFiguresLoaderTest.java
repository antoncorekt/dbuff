package com.ako.dbuff.service.draft.advice;

import com.ako.dbuff.dao.repo.SkillCountRepository;
import com.ako.dbuff.service.draft.DraftState;
import com.ako.dbuff.service.draft.DraftState.Cell;
import com.ako.dbuff.service.draft.DraftState.Player;
import com.ako.dbuff.service.draft.DraftState.PoolCell;
import com.ako.dbuff.service.draft.DraftState.Recognised;
import com.ako.dbuff.service.draft.DraftState.Side;
import com.ako.dbuff.service.draft.DraftState.Unrecognised;
import com.ako.dbuff.service.draft.advice.DraftFigures.HeroSkill;
import com.ako.dbuff.service.draft.advice.DraftFiguresLoader.Loaded;
import com.ako.dbuff.service.draft.advice.DraftFiguresLoader.Missing;
import com.ako.dbuff.service.draft.advice.DraftFiguresLoader.Ready;
import com.ako.dbuff.service.draft.advice.DraftFiguresLoader.Unavailable;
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
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DraftFiguresLoaderTest {
  private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");
  private static final GlobalSnapshot SNAPSHOT =
      new GlobalSnapshot("7.42", LocalDate.of(2026, 12, 23), 0);

  private final GlobalSkillStats stats = mock(GlobalSkillStats.class);
  private final GlobalSkillCatalog catalog = mock(GlobalSkillCatalog.class);
  private final SkillCountRepository counts = mock(SkillCountRepository.class);
  private final DraftFiguresLoader loader =
      new DraftFiguresLoader(
          stats, catalog, counts, new SkillStatProperties(), Clock.fixed(NOW, ZoneOffset.UTC));

  @BeforeEach
  void aDumpIsLoaded() {
    when(stats.snapshot()).thenReturn(Optional.of(SNAPSHOT));
  }

  @Test
  void says_that_there_is_no_dump() {
    when(stats.snapshot()).thenReturn(Optional.empty());

    assertThat(loader.load(state(10))).isEqualTo(new Unavailable(Missing.NO_DUMP));
  }

  @Test
  void allows_one_skill_in_ten_without_a_pick_position() {
    singles(9);

    assertThat(loader.load(state(10))).isInstanceOf(Ready.class);
  }

  @Test
  void refuses_more_than_one_in_ten_without_a_pick_position() {
    singles(8);

    assertThat(loader.load(state(10))).isEqualTo(new Unavailable(Missing.NO_PICK_POSITIONS));
  }

  @Test
  void counts_only_the_recognised_cells() {
    singles(9);
    List<PoolCell> pool = new ArrayList<>(state(10).pool());
    pool.add(new Unrecognised(new Cell(false, 30)));

    assertThat(loader.load(new DraftState(pool, List.of(), Side.RADIANT)))
        .isInstanceOf(Ready.class);
  }

  @Test
  void gathers_the_dump_and_each_focus_players_games_of_the_last_year() {
    singles(10);
    GlobalSkillStat hero = new GlobalSkillStat(3, null, 100, 50, 7.0);
    GlobalSkillStat pair = new GlobalSkillStat(1, 2L, 40, 20);
    GlobalSkillStat heroSkill = new GlobalSkillStat(3, 1L, 30, 12);
    when(catalog.all(SkillStatKind.HERO)).thenReturn(List.of(hero));
    when(catalog.all(SkillStatKind.SKILL_PAIR)).thenReturn(List.of(pair));
    when(catalog.all(SkillStatKind.HERO_SKILL)).thenReturn(List.of(heroSkill));
    Map<Long, SkillCounts> own = Map.of(1L, new SkillCounts(4, 3));
    SkillWindow window = SkillWindow.lastMonths(NOW, 12);
    when(counts.heldSkills(List.of(77L), window)).thenReturn(own);

    Loaded loaded = loader.load(state(10, player(0, 77L), player(1, null)));

    Ready ready = (Ready) loaded;
    assertThat(ready.snapshot()).isEqualTo(SNAPSHOT);
    assertThat(ready.figures().skills()).hasSize(10);
    assertThat(ready.figures().heroes()).containsOnly(Map.entry(3L, hero));
    assertThat(ready.figures().pairs()).containsOnly(Map.entry(SkillPair.of(1, 2), pair));
    assertThat(ready.figures().heroSkills())
        .containsOnly(Map.entry(new HeroSkill(3, 1), heroSkill));
    assertThat(ready.figures().playerSkills()).containsOnly(Map.entry(77L, own));
  }

  /** Skills 1 to {@code withPosition} have a position, the next one a row without. */
  private void singles(int withPosition) {
    List<GlobalSkillStat> rows = new ArrayList<>();
    LongStream.rangeClosed(1, withPosition)
        .forEach(id -> rows.add(new GlobalSkillStat(id, null, 10, 5, (double) id)));
    if (withPosition < 10) {
      rows.add(new GlobalSkillStat(withPosition + 1, null, 10, 5));
    }
    when(catalog.all(SkillStatKind.SKILL)).thenReturn(rows);
  }

  private static DraftState state(int skills, Player... players) {
    List<PoolCell> pool = new ArrayList<>();
    for (int i = 0; i < skills; i++) {
      pool.add(new Recognised(new Cell(false, i), i + 1, 5));
    }
    return new DraftState(pool, Arrays.asList(players), Side.RADIANT);
  }

  private static Player player(int row, Long account) {
    return new Player(Side.RADIANT, row, null, account, List.of(), null);
  }
}
