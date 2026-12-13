package com.ako.dbuff.service.ask.discord;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/**
 * Whether a message mentions the bot in its text. A reply ping does not count.
 *
 * @param mentions every way the bot can be written: the user, and its managed role, which Discord's
 *     autocomplete offers under the same name
 */
public record BotAddress(Set<String> mentions) {

  public static BotAddress of(String botUserId, String botRoleId) {
    Set<String> mentions = new HashSet<>();
    mentions.add("<@" + botUserId + ">");
    mentions.add("<@!" + botUserId + ">");
    if (botRoleId != null) {
      mentions.add("<@&" + botRoleId + ">");
    }
    return new BotAddress(mentions);
  }

  /** The message without the mentions, or empty when it does not mention the bot. */
  public Optional<String> questionIn(String content) {
    String question = content;
    for (String mention : mentions) {
      question = question.replace(mention, "");
    }
    return question.equals(content) ? Optional.empty() : Optional.of(question.strip());
  }
}
