package com.ako.dbuff.service.draft;

import com.ako.dbuff.dao.model.DbufInstanceConfigDomain;
import com.ako.dbuff.dao.model.PlayerDomain;
import com.ako.dbuff.service.draft.DraftState.Cell;
import com.ako.dbuff.service.draft.DraftState.Player;
import com.ako.dbuff.service.draft.DraftState.Recognised;
import com.ako.dbuff.service.draft.DraftState.Side;
import com.ako.dbuff.service.draft.advice.DraftFigures;
import com.ako.dbuff.service.draft.advice.DraftFiguresLoader;
import com.ako.dbuff.service.draft.report.DraftAdviceWording;
import com.ako.dbuff.service.draft.screen.AbilityIconLibrary;
import com.ako.dbuff.service.draft.screen.DraftScreenReader;
import com.ako.dbuff.service.instance.DbufInstanceConfigService;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillStatNames;
import com.ako.dbuff.service.windrun.GlobalSkillStat;
import com.ako.dbuff.service.windrun.GlobalSnapshot;
import com.ako.dbuff.service.windrun.WindrunProperties;
import com.ako.dbuff.service.windrun.WindrunWording;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.dao.QueryTimeoutException;

import static org.assertj.core.api.Assertions.assertThat;

class DraftAdviceServiceTest {

  private static final byte[] IMAGE = {1, 2, 3};
  private static final long ANTON = 7L;

  private final DraftAdviceProperties properties = new DraftAdviceProperties();
  private final DbufInstanceConfigService instances = Mockito.mock(DbufInstanceConfigService.class);
  private final AbilityIconLibrary icons = Mockito.mock(AbilityIconLibrary.class);
  private final DraftIconWarmUp warmUp = Mockito.mock(DraftIconWarmUp.class);
  private final DraftScreenReader reader = Mockito.mock(DraftScreenReader.class);
  private final DraftFiguresLoader loader = Mockito.mock(DraftFiguresLoader.class);
  private final SkillStatNames names =
      new SkillStatNames() {
        @Override
        public String hero(long heroId) {
          return "Hero " + heroId;
        }

        @Override
        public String skill(long abilityId) {
          return "Skill " + abilityId;
        }
      };
  private final DraftAdviceWording wording =
      new DraftAdviceWording(new WindrunWording(new WindrunProperties(), names), names);
  private final DraftAdviceService service =
      new DraftAdviceService(properties, instances, icons, warmUp, reader, loader, wording);

  private final DraftState state =
      new DraftState(
          List.of(new Recognised(new Cell(false, 0), 100, 1)),
          List.of(
              new Player(Side.RADIANT, 0, "Antom", ANTON, List.of(), null),
              new Player(Side.DIRE, 0, "Enemy", null, List.of(), null),
              new Player(Side.RADIANT, 1, null, null, List.of(), null)),
          Side.RADIANT);

  @BeforeEach
  void setUp() {
    properties.setEnabled(true);
    PlayerDomain anton = PlayerDomain.builder().id(ANTON).name("Anton").build();
    Mockito.when(instances.getDomainById("i"))
        .thenReturn(Optional.of(DbufInstanceConfigDomain.builder().players(Set.of(anton)).build()));
    Mockito.when(icons.ready()).thenReturn(true);
    Mockito.when(reader.read(IMAGE, Set.of(ANTON))).thenReturn(new DraftScreenReader.Read(state));
  }

  @Test
  void switchOff_touchesNothing() {
    properties.setEnabled(false);

    DraftAdviceService.Advice advice = service.advise("i", IMAGE);

    assertThat(advice.messages()).isEmpty();
    assertThat(advice.read()).isEmpty();
    Mockito.verifyNoInteractions(instances, icons, warmUp, reader, loader);
  }

  @Test
  void unknownInstance_addsNothing() {
    Mockito.when(instances.getDomainById("other")).thenReturn(Optional.empty());

    DraftAdviceService.Advice advice = service.advise("other", IMAGE);

    assertThat(advice.messages()).isEmpty();
    assertThat(advice.read()).isEmpty();
    Mockito.verifyNoInteractions(reader, loader);
  }

  @Test
  void iconsNotReady_saysSoAndLoadsThemWithoutReading() {
    Mockito.when(icons.ready()).thenReturn(false);

    DraftAdviceService.Advice advice = service.advise("i", IMAGE);

    assertThat(advice.messages()).containsExactly(wording.iconsNotReady());
    assertThat(advice.read()).isEmpty();
    Mockito.verify(warmUp).loadInBackground();
    Mockito.verifyNoInteractions(reader, loader);
  }

  @Test
  void tooFewSkills_givesTheCount() {
    Mockito.when(reader.read(IMAGE, Set.of(ANTON)))
        .thenReturn(new DraftScreenReader.TooFewSkills(39));

    assertThat(service.advise("i", IMAGE).messages())
        .containsExactly("No draft advice: only 39 skills were recognised.");
  }

  @Test
  void read_givesTheMessagesAndScoutsOnlyWhoIsNotOurs() {
    GlobalSkillStat stat = new GlobalSkillStat(100, null, 10, 6, 3.0);
    Mockito.when(loader.load(state))
        .thenReturn(
            new DraftFiguresLoader.Ready(
                new DraftFigures(Map.of(100L, stat), Map.of(), Map.of(), Map.of(), Map.of()),
                new GlobalSnapshot("7.39", LocalDate.of(2026, 12, 23), 0)));

    DraftAdviceService.Advice advice = service.advise("i", IMAGE);

    assertThat(advice.messages()).hasSize(3);
    assertThat(advice.messages().getFirst())
        .startsWith("**Draft advice**\n**Antom** (Radiant 1), turn 1: take **Skill 100**");
    assertThat(advice.read())
        .contains(new DraftAdviceService.Scouting(Set.of(ANTON), List.of("Enemy")));
  }

  @Test
  void iconsReady_stillAsksForTheMissingOnes() {
    Mockito.when(loader.load(state))
        .thenReturn(new DraftFiguresLoader.Unavailable(DraftFiguresLoader.Missing.NO_DUMP));

    service.advise("i", IMAGE);

    Mockito.verify(warmUp).loadInBackground();
  }

  @Test
  void noDump_givesItsLineAndKeepsTheNames() {
    Mockito.when(loader.load(state))
        .thenReturn(new DraftFiguresLoader.Unavailable(DraftFiguresLoader.Missing.NO_DUMP));

    DraftAdviceService.Advice advice = service.advise("i", IMAGE);

    assertThat(advice.messages()).containsExactly("No draft advice: no Windrun dump is loaded.");
    assertThat(advice.read())
        .map(DraftAdviceService.Scouting::opponents)
        .contains(List.of("Enemy"));
  }

  @Test
  void figuresFailing_keepsTheNames() {
    Mockito.when(loader.load(state)).thenThrow(new QueryTimeoutException("slow"));

    DraftAdviceService.Advice advice = service.advise("i", IMAGE);

    assertThat(advice.messages()).containsExactly(wording.failed());
    assertThat(advice.read()).isPresent();
  }

  @Test
  void readingFailing_leavesTheScoutToTheImage() {
    Mockito.when(reader.read(IMAGE, Set.of(ANTON)))
        .thenThrow(new IllegalStateException("Vision is down"));

    DraftAdviceService.Advice advice = service.advise("i", IMAGE);

    assertThat(advice.messages()).containsExactly(wording.failed());
    assertThat(advice.read()).isEmpty();
  }
}
