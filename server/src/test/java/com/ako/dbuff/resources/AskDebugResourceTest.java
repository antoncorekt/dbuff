package com.ako.dbuff.resources;

import com.ako.dbuff.resources.AskDebugResource.DebugAskRequest;
import com.ako.dbuff.resources.AskDebugResource.DebugAskResponse;
import com.ako.dbuff.resources.model.DbufInstanceConfigResponse;
import com.ako.dbuff.service.ask.AskAnswer;
import com.ako.dbuff.service.ask.AskContext;
import com.ako.dbuff.service.ask.AskConversationService;
import com.ako.dbuff.service.discord.command.PlayerReferenceResolver;
import com.ako.dbuff.service.discord.command.PlayerReferenceResolver.ResolvedPlayer;
import com.ako.dbuff.service.instance.DbufInstanceConfigService;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AskDebugResourceTest {

  private final AskConversationService conversation = mock(AskConversationService.class);
  private final DbufInstanceConfigService instances = mock(DbufInstanceConfigService.class);
  private final PlayerReferenceResolver resolver = mock(PlayerReferenceResolver.class);
  private final AskDebugResource resource = new AskDebugResource(conversation, instances, resolver);
  private final ResolvedPlayer me = new ResolvedPlayer(208611215L, "me");

  @BeforeEach
  void setUp() {
    DbufInstanceConfigResponse instance = mock(DbufInstanceConfigResponse.class);
    when(instance.getId()).thenReturn("inst");
    when(instance.getGameModes()).thenReturn(Set.of("game_mode_ability_draft"));
    when(instances.getByDiscordChannelId("chan")).thenReturn(Optional.of(instance));
    when(resolver.focusGroup("chan")).thenReturn(List.of(me));
    when(conversation.answer(any(), any(), any())).thenReturn(new AskAnswer("hi", "end_turn", 2));
  }

  private static MockHttpServletRequest from(String address) {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setRemoteAddr(address);
    return request;
  }

  @Test
  void refusesNonLoopbackCallers() {
    ResponseEntity<?> response =
        resource.ask(from("203.0.113.5"), new DebugAskRequest("chan", "q", null, null));

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    verify(conversation, never()).answer(any(), any(), any());
  }

  @Test
  void rejectsUnregisteredChannel() {
    ResponseEntity<?> response =
        resource.ask(from("127.0.0.1"), new DebugAskRequest("other", "q", null, null));

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
  }

  @Test
  void opensThreadAndAnswersForLoopbackCaller() {
    ResponseEntity<?> response =
        resource.ask(from("127.0.0.1"), new DebugAskRequest("chan", "what?", null, null));

    DebugAskResponse body = (DebugAskResponse) response.getBody();
    assertThat(body.answer()).isEqualTo("hi");
    assertThat(body.toolCalls()).isEqualTo(2);
    assertThat(body.threadId()).startsWith("debug-");
    verify(conversation).openThread(eq(body.threadId()), eq("inst"), eq("chan"), eq("debug"));
    verify(conversation).answer(eq(body.threadId()), any(AskContext.class), eq("what?"));
  }

  @Test
  void followUpReusesTheThread() {
    resource.ask(from("::1"), new DebugAskRequest("chan", "and bob?", "debug-1", null));

    verify(conversation, never()).openThread(any(), any(), any(), any());
    verify(conversation).answer(eq("debug-1"), any(AskContext.class), eq("and bob?"));
  }
}
