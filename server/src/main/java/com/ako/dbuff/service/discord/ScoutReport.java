package com.ako.dbuff.service.discord;

import com.ako.dbuff.resources.model.ExternalPlayerStatisticResponse;
import com.ako.dbuff.service.discord.command.AsyncReply;
import com.ako.dbuff.service.draft.DraftAdviceService;
import com.ako.dbuff.service.ranking.ScoreboardStatisticService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** What is posted about one scoreboard screenshot, however it was asked for. */
@Component
@RequiredArgsConstructor
public class ScoutReport {

  private final ScoreboardStatisticService scoreboardStatisticService;
  private final DiscordStatisticFormatter formatter;
  private final DraftAdviceService draftAdviceService;

  public void post(AsyncReply reply, String instanceId, byte[] image) {
    DraftAdviceService.Advice advice = draftAdviceService.advise(instanceId, image);
    advice.messages().forEach(reply::post);
    // A screen that was read is not sent to the text detector a second time.
    List<ExternalPlayerStatisticResponse> opponents =
        advice
            .read()
            .map(
                read ->
                    scoreboardStatisticService.getStatisticsForNames(
                        read.focusPlayerIds(), read.opponents()))
            .orElseGet(
                () -> scoreboardStatisticService.getStatisticsForInstance(instanceId, image));
    if (opponents.isEmpty()) {
      reply.post("No opponents detected on the scoreboard.");
      return;
    }

    reply.post("Found **" + opponents.size() + "** opponents:");
    opponents.forEach(opponent -> reply.postLines(formatter.formatPlayer(opponent)));
  }
}
