package com.ako.dbuff.service.discord;

import com.ako.dbuff.dao.model.DbufInstanceConfigDomain;
import com.ako.dbuff.resources.model.ExternalPlayerStatisticResponse;
import com.ako.dbuff.service.discord.command.AsyncReply;
import com.ako.dbuff.service.draft.DraftAdviceProperties;
import com.ako.dbuff.service.draft.DraftAdviceService;
import com.ako.dbuff.service.draft.DraftIconWarmUp;
import com.ako.dbuff.service.draft.DraftState;
import com.ako.dbuff.service.draft.advice.DraftFiguresLoader;
import com.ako.dbuff.service.draft.report.DraftAdviceWording;
import com.ako.dbuff.service.draft.screen.AbilityIconLibrary;
import com.ako.dbuff.service.draft.screen.DraftScreenReader;
import com.ako.dbuff.service.instance.DbufInstanceConfigService;
import com.ako.dbuff.service.ranking.ScoreboardStatisticService;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.dv8tion.jda.api.entities.MessageEmbed;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ScoutReportTest {

  private static final byte[] IMAGE = {1, 2, 3};

  private final List<String> posts = new ArrayList<>();
  private ScoreboardStatisticService scoreboardStatisticService;
  private DiscordStatisticFormatter formatter;
  private ScoutReport report;
  private final DraftAdviceProperties properties = new DraftAdviceProperties();
  private final DbufInstanceConfigService instances = Mockito.mock(DbufInstanceConfigService.class);
  private final AbilityIconLibrary icons = Mockito.mock(AbilityIconLibrary.class);
  private final DraftScreenReader reader = Mockito.mock(DraftScreenReader.class);
  private final DraftFiguresLoader loader = Mockito.mock(DraftFiguresLoader.class);
  private final DraftAdviceWording wording = new DraftAdviceWording(null, null);

  private final AsyncReply reply =
      new AsyncReply() {
        @Override
        public void post(String message) {
          posts.add(message);
        }

        @Override
        public void postEmbed(MessageEmbed embed) {
          throw new AssertionError("no embed expected");
        }

        @Override
        public void fail(String message) {
          throw new AssertionError("the caller reports failures");
        }
      };

  @BeforeEach
  void setUp() {
    scoreboardStatisticService = Mockito.mock(ScoreboardStatisticService.class);
    formatter = Mockito.mock(DiscordStatisticFormatter.class);
    DraftAdviceService advice =
        new DraftAdviceService(
            properties,
            instances,
            icons,
            Mockito.mock(DraftIconWarmUp.class),
            reader,
            loader,
            wording);
    report = new ScoutReport(scoreboardStatisticService, formatter, advice);
  }

  @Test
  void post_noOpponents_saysSo() {
    Mockito.when(scoreboardStatisticService.getStatisticsForInstance("instance-1", IMAGE))
        .thenReturn(List.of());

    report.post(reply, "instance-1", IMAGE);

    assertThat(posts).containsExactly("No opponents detected on the scoreboard.");
  }

  @Test
  void post_twoOpponents_announcesTheCountThenEachInOrder() {
    ExternalPlayerStatisticResponse first = opponent("One");
    ExternalPlayerStatisticResponse second = opponent("Two");
    Mockito.when(scoreboardStatisticService.getStatisticsForInstance("instance-1", IMAGE))
        .thenReturn(List.of(first, second));
    Mockito.when(formatter.formatPlayer(first)).thenReturn(List.of("one a", "one b"));
    Mockito.when(formatter.formatPlayer(second)).thenReturn(List.of("two"));

    report.post(reply, "instance-1", IMAGE);

    assertThat(posts).containsExactly("Found **2** opponents:", "one a", "one b", "two");
    Mockito.verifyNoInteractions(instances, icons, reader, loader);
  }

  @Test
  void post_draftRead_postsTheAdviceFirstAndDoesNotReadTheImageTwice() {
    switchOn();
    Mockito.when(reader.read(IMAGE, Set.of()))
        .thenReturn(
            new DraftScreenReader.Read(
                new DraftState(List.of(), List.of(), DraftState.Side.RADIANT)));
    Mockito.when(loader.load(Mockito.any()))
        .thenReturn(
            new DraftFiguresLoader.Unavailable(DraftFiguresLoader.Missing.NO_PICK_POSITIONS));
    ExternalPlayerStatisticResponse first = opponent("One");
    Mockito.when(scoreboardStatisticService.getStatisticsForNames(Set.of(), List.of()))
        .thenReturn(List.of(first));
    Mockito.when(formatter.formatPlayer(first)).thenReturn(List.of("one"));

    report.post(reply, "instance-1", IMAGE);

    assertThat(posts)
        .containsExactly(
            wording.unavailable(DraftFiguresLoader.Missing.NO_PICK_POSITIONS),
            "Found **1** opponents:",
            "one");
    Mockito.verify(scoreboardStatisticService, Mockito.never())
        .getStatisticsForInstance(Mockito.any(), Mockito.any());
  }

  @Test
  void post_draftRead_opponentNamesCannotPing() {
    switchOn();
    Mockito.when(reader.read(IMAGE, Set.of()))
        .thenReturn(
            new DraftScreenReader.Read(
                new DraftState(List.of(), List.of(), DraftState.Side.RADIANT)));
    Mockito.when(loader.load(Mockito.any()))
        .thenReturn(new DraftFiguresLoader.Unavailable(DraftFiguresLoader.Missing.NO_DUMP));
    Mockito.when(scoreboardStatisticService.getStatisticsForNames(Set.of(), List.of()))
        .thenReturn(List.of(opponent("@everyone")));
    Mockito.when(formatter.formatPlayer(Mockito.any()))
        .thenAnswer(
            call -> List.of(call.<ExternalPlayerStatisticResponse>getArgument(0).getPlayerName()));

    report.post(reply, "instance-1", IMAGE);

    assertThat(posts.getLast()).isEqualTo("@\u200Beveryone");
  }

  @ParameterizedTest
  @EnumSource(DraftScreenReader.Refusal.class)
  void post_refusedScreen_saysWhyAndScoutsAsBefore(DraftScreenReader.Refusal refusal) {
    switchOn();
    Mockito.when(reader.read(IMAGE, Set.of())).thenReturn(new DraftScreenReader.Refused(refusal));

    report.post(reply, "instance-1", IMAGE);

    assertThat(posts)
        .containsExactly(wording.refused(refusal), "No opponents detected on the scoreboard.");
  }

  @Test
  void post_adviceThrows_stillScoutsTheOpponents() {
    switchOn();
    Mockito.when(reader.read(IMAGE, Set.of())).thenThrow(new IllegalArgumentException("bad"));

    report.post(reply, "instance-1", IMAGE);

    assertThat(posts).containsExactly(wording.failed(), "No opponents detected on the scoreboard.");
  }

  private void switchOn() {
    properties.setEnabled(true);
    Mockito.when(instances.getDomainById("instance-1"))
        .thenReturn(Optional.of(DbufInstanceConfigDomain.builder().build()));
    Mockito.when(icons.ready()).thenReturn(true);
  }

  @Test
  void post_failure_reachesTheCallerAndPostsNothing() {
    IllegalStateException failure = new IllegalStateException("OCR is unavailable");
    Mockito.when(scoreboardStatisticService.getStatisticsForInstance("instance-1", IMAGE))
        .thenThrow(failure);

    assertThatThrownBy(() -> report.post(reply, "instance-1", IMAGE)).isSameAs(failure);
    assertThat(posts).isEmpty();
  }

  private static ExternalPlayerStatisticResponse opponent(String name) {
    return ExternalPlayerStatisticResponse.builder().playerName(name).build();
  }
}
