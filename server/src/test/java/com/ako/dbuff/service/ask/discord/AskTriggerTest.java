package com.ako.dbuff.service.ask.discord;

import com.ako.dbuff.service.ask.discord.AskTrigger.Decision;
import com.ako.dbuff.service.ask.discord.AskTrigger.MessageFacts;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AskTriggerTest {

  private static MessageFacts channel(String content) {
    return new MessageFacts(false, false, false, false, false, content, false, "!");
  }

  @Test
  void aPlainChannelMessage_isANewQuestion() {
    assertThat(AskTrigger.decide(channel("who has the best win rate?")))
        .isEqualTo(Decision.NEW_QUESTION);
  }

  @Test
  void aMessageInAnAskThread_isAFollowUp() {
    assertThat(
            AskTrigger.decide(
                new MessageFacts(false, true, true, false, false, "and last week?", false, "!")))
        .isEqualTo(Decision.FOLLOW_UP);
  }

  @Test
  void aTextCommand_isIgnored() {
    assertThat(AskTrigger.decide(channel("!stats Anton"))).isEqualTo(Decision.IGNORE);
  }

  @Test
  void aSlashMessage_isIgnored() {
    assertThat(AskTrigger.decide(channel("/x"))).isEqualTo(Decision.IGNORE);
  }

  @Test
  void aMessageWithAnImage_isIgnored() {
    assertThat(
            AskTrigger.decide(
                new MessageFacts(false, false, false, false, false, "look", true, "!")))
        .isEqualTo(Decision.IGNORE);
  }

  @Test
  void aBot_isIgnored() {
    assertThat(
            AskTrigger.decide(
                new MessageFacts(true, false, false, false, false, "hello", false, "!")))
        .isEqualTo(Decision.IGNORE);
  }

  @Test
  void aThreadThatIsNotAnAskThread_isIgnored() {
    assertThat(
            AskTrigger.decide(
                new MessageFacts(false, true, false, false, false, "hello", false, "!")))
        .isEqualTo(Decision.IGNORE);
  }

  @Test
  void blankContent_isIgnored() {
    assertThat(AskTrigger.decide(channel("   "))).isEqualTo(Decision.IGNORE);
    assertThat(AskTrigger.decide(channel(null))).isEqualTo(Decision.IGNORE);
  }

  @Test
  void aCommandInAnAskThread_isIgnored() {
    assertThat(
            AskTrigger.decide(
                new MessageFacts(false, true, true, false, false, "!stats", false, "!")))
        .isEqualTo(Decision.IGNORE);
  }

  private static MessageFacts matchThread(boolean askThread, boolean addressed, String content) {
    return new MessageFacts(false, true, askThread, true, addressed, content, false, "!");
  }

  @Test
  void chatterInAMatchThread_isIgnoredEvenOnceAConversationExists() {
    assertThat(AskTrigger.decide(matchThread(false, false, "gg"))).isEqualTo(Decision.IGNORE);
    assertThat(AskTrigger.decide(matchThread(true, false, "gg"))).isEqualTo(Decision.IGNORE);
  }

  @Test
  void aMentionInAMatchThread_startsAndThenContinuesTheConversation() {
    assertThat(AskTrigger.decide(matchThread(false, true, "who fed?")))
        .isEqualTo(Decision.FIRST_IN_MATCH_THREAD);
    assertThat(AskTrigger.decide(matchThread(true, true, "and why?")))
        .isEqualTo(Decision.FOLLOW_UP);
  }

  @Test
  void aCommandOrNothingAfterTheMention_isIgnored() {
    assertThat(AskTrigger.decide(matchThread(false, true, "!stats"))).isEqualTo(Decision.IGNORE);
    assertThat(AskTrigger.decide(matchThread(false, true, ""))).isEqualTo(Decision.IGNORE);
  }
}
