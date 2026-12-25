package com.ako.dbuff.service.discord;

import com.ako.dbuff.resources.model.ExternalPlayerStatisticResponse;
import com.ako.dbuff.service.discord.command.AsyncReply;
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

  public void post(AsyncReply reply, String instanceId, byte[] image) {
    List<ExternalPlayerStatisticResponse> opponents =
        scoreboardStatisticService.getStatisticsForInstance(instanceId, image);
    if (opponents.isEmpty()) {
      reply.post("No opponents detected on the scoreboard.");
      return;
    }

    reply.post("Found **" + opponents.size() + "** opponents:");
    opponents.forEach(opponent -> reply.postLines(formatter.formatPlayer(opponent)));
  }
}
