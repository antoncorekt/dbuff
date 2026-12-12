package com.ako.dbuff.service.ask.discord;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BotAddressTest {

  private final BotAddress bot = BotAddress.of("10", "20");

  @Test
  void theUserAndTheRoleMention_areBothRemovedFromTheQuestion() {
    assertThat(bot.questionIn("<@10> who fed?")).contains("who fed?");
    assertThat(bot.questionIn("who fed <@!10>")).contains("who fed");
    assertThat(bot.questionIn("<@&20> who fed?")).contains("who fed?");
  }

  @Test
  void aMessageWithoutAMentionOfTheBot_isNotAddressedToIt() {
    assertThat(bot.questionIn("dbuff who fed?")).isEmpty();
    assertThat(bot.questionIn("<@11> <@&21> gg")).isEmpty();
  }

  @Test
  void aBotWithoutAManagedRole_isStillMentionedAsAUser() {
    assertThat(BotAddress.of("10", null).questionIn("<@10> hi")).contains("hi");
  }
}
