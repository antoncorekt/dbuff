package com.ako.dbuff.service.draft;

import jakarta.annotation.PostConstruct;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** Bound from {@code draft.advice.*}. */
@Data
@Configuration
@ConfigurationProperties(prefix = "draft.advice")
public class DraftAdviceProperties {
  static final int MAX_PRIOR_GAMES = 500;
  static final int MAX_PRIOR_PAIR_GAMES = 10_000;

  private boolean enabled = false;

  /**
   * A player's own record of a skill counts as if he had this many more games at the global rate.
   */
  private int priorGames = 20;

  /** The lift of a pair seen in this many games counts for half. */
  private int priorPairGames = 300;

  @PostConstruct
  void validate() {
    requireRange("draft.advice.prior-games", priorGames, MAX_PRIOR_GAMES);
    requireRange("draft.advice.prior-pair-games", priorPairGames, MAX_PRIOR_PAIR_GAMES);
  }

  private static void requireRange(String name, int value, int max) {
    if (value < 0 || value > max) {
      throw new IllegalStateException(name + " must be 0 to " + max + ", not " + value);
    }
  }
}
