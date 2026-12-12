package com.ako.dbuff.service.player;

import com.ako.dbuff.dao.model.PlayerDomain;
import com.ako.dbuff.dao.repo.PlayerRepo;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.fail;

@DataJpaTest
@ActiveProfiles("test")
class PlayerRegistryTest {

  private static final Long ACCOUNT_ID = 204429164L;
  private static final Supplier<String> NOT_ASKED = () -> fail("persona must not be fetched");

  @Autowired private PlayerRepo playerRepo;

  private PlayerRegistry registry;

  @BeforeEach
  void setUp() {
    registry = new PlayerRegistry(playerRepo);
  }

  @Test
  void getOrCreate_knownAccount_keepsItsRowWhateverThePersonaIsNow() {
    save(ACCOUNT_ID, "Termit", "d-1");

    PlayerDomain player = registry.getOrCreate(ACCOUNT_ID, NOT_ASKED);

    assertThat(player.getName()).isEqualTo("Termit");
    assertThat(player.getDiscordUserId()).isEqualTo("d-1");
    assertThat(playerRepo.count()).isEqualTo(1);
  }

  @Test
  void getOrCreate_accountWithSeveralRows_prefersTheLinkedOne() {
    save(ACCOUNT_ID, "OldName", null);
    save(ACCOUNT_ID, "NewName", "d-1");

    assertThat(registry.getOrCreate(ACCOUNT_ID, NOT_ASKED).getName()).isEqualTo("NewName");
  }

  @Test
  void getOrCreate_nameOfAnotherAccount_doesNotTakeOverItsRow() {
    save(111L, "Pudge", "d-1");

    PlayerDomain player = registry.getOrCreate(ACCOUNT_ID, () -> "Pudge");

    assertThat(player.getName()).isEqualTo("Pudge (" + ACCOUNT_ID + ")");
    PlayerDomain other = playerRepo.findById("Pudge").orElseThrow();
    assertThat(other.getId()).isEqualTo(111L);
    assertThat(other.getDiscordUserId()).isEqualTo("d-1");
  }

  @Test
  void getOrCreate_rowWithoutAccount_isAdoptedWithItsLink() {
    save(null, "Pudge", "d-1");

    PlayerDomain player = registry.getOrCreate(ACCOUNT_ID, () -> "Pudge");

    assertThat(player.getId()).isEqualTo(ACCOUNT_ID);
    assertThat(player.getDiscordUserId()).isEqualTo("d-1");
    assertThat(playerRepo.count()).isEqualTo(1);
  }

  @Test
  void getOrCreate_noPersona_usesAPlaceholderName() {
    assertThat(registry.getOrCreate(ACCOUNT_ID, () -> null).getName())
        .isEqualTo("Player_" + ACCOUNT_ID);
  }

  @Test
  void link_movesTheDiscordUserFromTheirEarlierPlayer() {
    save(111L, "Pudge", "d-1");
    save(ACCOUNT_ID, "Termit", null);

    registry.link(ACCOUNT_ID, "d-1");

    assertThat(playerRepo.findByDiscordUserId("d-1").orElseThrow().getName()).isEqualTo("Termit");
  }

  @Test
  void link_accountWithSeveralRows_leavesOneLink() {
    save(ACCOUNT_ID, "OldName", "d-2");
    save(ACCOUNT_ID, "NewName", null);

    registry.link(ACCOUNT_ID, "d-1");

    assertThat(playerRepo.findAllByDiscordUserIdIsNotNull())
        .extracting(PlayerDomain::getDiscordUserId)
        .containsExactly("d-1");
  }

  @Test
  void link_unknownAccount_isEmptyAndKeepsTheEarlierLink() {
    save(111L, "Pudge", "d-1");

    assertThat(registry.link(ACCOUNT_ID, "d-1")).isEmpty();
    assertThat(playerRepo.findByDiscordUserId("d-1")).isPresent();
  }

  private void save(Long accountId, String name, String discordUserId) {
    playerRepo.save(
        PlayerDomain.builder().id(accountId).name(name).discordUserId(discordUserId).build());
  }
}
