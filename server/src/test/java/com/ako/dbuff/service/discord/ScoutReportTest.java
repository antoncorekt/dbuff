package com.ako.dbuff.service.discord;

import com.ako.dbuff.resources.model.ExternalPlayerStatisticResponse;
import com.ako.dbuff.service.discord.command.AsyncReply;
import com.ako.dbuff.service.ranking.ScoreboardStatisticService;
import java.util.ArrayList;
import java.util.List;
import net.dv8tion.jda.api.entities.MessageEmbed;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ScoutReportTest {

  private static final byte[] IMAGE = {1, 2, 3};

  private final List<String> posts = new ArrayList<>();
  private ScoreboardStatisticService scoreboardStatisticService;
  private DiscordStatisticFormatter formatter;
  private ScoutReport report;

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
    report = new ScoutReport(scoreboardStatisticService, formatter);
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
