package com.ako.dbuff.service.draft.screen;

import com.ako.dbuff.dao.model.PlayerDomain;
import java.util.Arrays;
import java.util.List;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FocusPlayerMatcherTest {
  private static final OptionalLong NONE = OptionalLong.empty();

  private static PlayerDomain player(long id, String name) {
    return PlayerDomain.builder().id(id).name(name).build();
  }

  private static List<OptionalLong> match(List<String> read, PlayerDomain... focus) {
    return FocusPlayerMatcher.match(read, List.of(focus));
  }

  @Test
  void matches_the_exact_name_whatever_the_case_and_alphabet() {
    assertThat(
            match(
                Arrays.asList("пастух ЛОЛЕЙ", null, "TiT", "Stranger"),
                player(1, "Пастух лолей"),
                player(2, "tit")))
        .containsExactly(OptionalLong.of(1), NONE, OptionalLong.of(2), NONE);
  }

  @Test
  void ignores_a_tag_in_the_stored_name() {
    assertThat(match(List.of("TERMIT"), player(1, "[RU] Termit")))
        .containsExactly(OptionalLong.of(1));
  }

  @Test
  void matches_a_name_two_letters_off() {
    assertThat(match(List.of("Profesxr"), player(1, "Professor")))
        .containsExactly(OptionalLong.of(1));
  }

  @Test
  void does_not_match_a_name_three_letters_off() {
    assertThat(match(List.of("Profexxr"), player(1, "Professor"))).containsExactly(NONE);
  }

  @Test
  void allows_a_misread_letter_from_five_letters_on() {
    assertThat(match(List.of("Greda"), player(1, "Greed"))).containsExactly(OptionalLong.of(1));
    assertThat(match(List.of("Gred"), player(1, "Greed"))).containsExactly(NONE);
    assertThat(match(List.of("Termi"), player(1, "Term"))).containsExactly(NONE);
  }

  @Test
  void two_accounts_equally_close_give_no_match() {
    assertThat(match(List.of("Player3"), player(1, "Player1"), player(2, "Player2")))
        .containsExactly(NONE);
  }

  @Test
  void the_closer_of_two_accounts_wins() {
    assertThat(match(List.of("Player1"), player(1, "Player1"), player(2, "Player2")))
        .containsExactly(OptionalLong.of(1));
  }

  @Test
  void two_old_names_of_one_account_are_no_tie() {
    assertThat(match(List.of("Player3"), player(1, "Player1"), player(1, "Player2")))
        .containsExactly(OptionalLong.of(1));
  }

  @Test
  void an_account_goes_to_the_closest_name_only() {
    assertThat(match(List.of("Professon", "Professor"), player(1, "Professor")))
        .containsExactly(NONE, OptionalLong.of(1));
  }

  @Test
  void two_names_equally_close_to_one_account_give_no_match() {
    assertThat(match(List.of("Professon", "Professol"), player(1, "Professor")))
        .containsExactly(NONE, NONE);
  }

  @Test
  void ignores_a_stored_player_without_an_account() {
    assertThat(match(List.of("TERMIT"), PlayerDomain.builder().name("TERMIT").build()))
        .containsExactly(NONE);
  }
}
