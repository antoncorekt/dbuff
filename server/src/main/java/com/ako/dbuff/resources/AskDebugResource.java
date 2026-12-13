package com.ako.dbuff.resources;

import com.ako.dbuff.resources.model.DbufInstanceConfigResponse;
import com.ako.dbuff.service.ask.AskAnswer;
import com.ako.dbuff.service.ask.AskContext;
import com.ako.dbuff.service.ask.AskConversationService;
import com.ako.dbuff.service.discord.command.PlayerReferenceResolver;
import com.ako.dbuff.service.discord.command.PlayerReferenceResolver.ResolvedPlayer;
import com.ako.dbuff.service.instance.DbufInstanceConfigService;
import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Asks the ask feature a question without Discord, to check the setup on a local run. Off unless
 * both {@code ask.enabled} and {@code ask.debug-api.enabled} are true, and it answers only to
 * loopback callers. Nothing in the deployment sets the flag.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/ask/debug")
@ConditionalOnProperty(
    name = {"ask.enabled", "ask.debug-api.enabled"},
    havingValue = "true")
public class AskDebugResource {

  private final AskConversationService conversation;
  private final DbufInstanceConfigService instanceConfigService;
  private final PlayerReferenceResolver playerResolver;

  /**
   * @param channelId a registered channel; its instance, focus group and game modes are used
   * @param question the question text
   * @param threadId a thread id returned by an earlier call, to ask a follow-up; omit to start one
   * @param askerAccountId the focus group member who is "me"; defaults to the first member
   */
  public record DebugAskRequest(
      String channelId, String question, String threadId, Long askerAccountId) {}

  public record DebugAskResponse(
      String threadId, String answer, String stopReason, int toolCalls) {}

  @PostMapping
  public ResponseEntity<?> ask(HttpServletRequest http, @RequestBody DebugAskRequest request) {
    if (!isLoopback(http.getRemoteAddr())) {
      return ResponseEntity.status(HttpStatus.FORBIDDEN).body("local callers only");
    }
    DbufInstanceConfigResponse instance =
        instanceConfigService.getByDiscordChannelId(request.channelId()).orElse(null);
    if (instance == null) {
      return ResponseEntity.badRequest().body("channel is not registered: " + request.channelId());
    }
    List<ResolvedPlayer> focusGroup = playerResolver.focusGroup(request.channelId());
    ResolvedPlayer asker =
        focusGroup.stream()
            .filter(
                p ->
                    request.askerAccountId() == null
                        || request.askerAccountId().equals(p.accountId()))
            .findFirst()
            .orElse(null);
    if (asker == null) {
      return ResponseEntity.badRequest().body("asker is not in the focus group of the channel");
    }

    String threadId = request.threadId();
    if (threadId == null) {
      threadId = "debug-" + UUID.randomUUID();
      conversation.openThread(threadId, instance.getId(), request.channelId(), "debug");
    }
    AskContext context =
        new AskContext(
            instance.getId(),
            request.channelId(),
            focusGroup,
            asker,
            LocalDate.now(ZoneOffset.UTC),
            instance.getGameModes(),
            null);
    AskAnswer answer = conversation.answer(threadId, context, request.question());
    return ResponseEntity.ok(
        new DebugAskResponse(threadId, answer.text(), answer.stopReason(), answer.toolCalls()));
  }

  private static boolean isLoopback(String remoteAddr) {
    try {
      return InetAddress.getByName(remoteAddr).isLoopbackAddress();
    } catch (UnknownHostException e) {
      return false;
    }
  }
}
