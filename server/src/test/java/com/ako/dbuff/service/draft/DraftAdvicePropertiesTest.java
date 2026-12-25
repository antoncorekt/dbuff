package com.ako.dbuff.service.draft;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DraftAdvicePropertiesTest {

  @Test
  void is_off_by_default_with_valid_priors() {
    DraftAdviceProperties properties = new DraftAdviceProperties();

    assertThat(properties.isEnabled()).isFalse();
    assertThat(properties.getPriorGames()).isEqualTo(20);
    assertThat(properties.getPriorPairGames()).isEqualTo(300);
    assertThatCode(properties::validate).doesNotThrowAnyException();
  }

  @Test
  void takes_the_limits() {
    assertThatCode(() -> with(0, 0).validate()).doesNotThrowAnyException();
    assertThatCode(() -> with(500, 10_000).validate()).doesNotThrowAnyException();
  }

  @Test
  void refuses_prior_games_outside_the_limits_and_names_the_setting() {
    assertThatThrownBy(() -> with(-1, 300).validate())
        .hasMessage("draft.advice.prior-games must be 0 to 500, not -1");
    assertThatThrownBy(() -> with(501, 300).validate()).hasMessageContaining("prior-games");
  }

  @Test
  void refuses_prior_pair_games_outside_the_limits() {
    assertThatThrownBy(() -> with(20, -1).validate()).hasMessageContaining("prior-pair-games");
    assertThatThrownBy(() -> with(20, 10_001).validate())
        .hasMessage("draft.advice.prior-pair-games must be 0 to 10000, not 10001");
  }

  private static DraftAdviceProperties with(int priorGames, int priorPairGames) {
    DraftAdviceProperties properties = new DraftAdviceProperties();
    properties.setPriorGames(priorGames);
    properties.setPriorPairGames(priorPairGames);
    return properties;
  }
}
