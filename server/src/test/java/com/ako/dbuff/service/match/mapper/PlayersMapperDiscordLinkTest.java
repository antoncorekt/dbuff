package com.ako.dbuff.service.match.mapper;

import com.ako.dbuff.dao.model.MatchDomain;
import com.ako.dbuff.dao.model.PlayerDomain;
import com.ako.dbuff.dao.repo.AbilityRepo;
import com.ako.dbuff.dao.repo.ItemRepository;
import com.ako.dbuff.dao.repo.KillLogRepo;
import com.ako.dbuff.dao.repo.PlayerGameStatisticRepo;
import com.ako.dbuff.dao.repo.PlayerRepo;
import com.ako.dbuff.dotapi.model.MatchResponsePlayersInner;
import com.ako.dbuff.service.constant.ConstantsManagers;
import com.ako.dbuff.service.constant.data.HeroConstant;
import com.ako.dbuff.service.player.PlayerRegistry;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DataJpaTest
@ActiveProfiles("test")
class PlayersMapperDiscordLinkTest {

  private static final Long ACCOUNT_ID = 204429164L;

  @Autowired private PlayerRepo playerRepo;

  @Test
  void handle_keepsTheDiscordLinkOfAKnownPlayer() {
    playerRepo.save(
        PlayerDomain.builder().id(ACCOUNT_ID).name("Termit").discordUserId("d-1").build());

    process("Termit");

    assertThat(playerRepo.findByName("Termit").orElseThrow().getDiscordUserId()).isEqualTo("d-1");
  }

  private void process(String personaname) {
    ConstantsManagers constants = mock(ConstantsManagers.class);
    when(constants.getHeroConstantMap())
        .thenReturn(Map.of("1", new HeroConstant("1", "npc_dota_hero_antimage", "Anti-Mage")));
    PlayersMapper mapper =
        new PlayersMapper(
            new PlayerRegistry(playerRepo),
            mock(PlayerGameStatisticRepo.class),
            mock(ItemRepository.class),
            mock(AbilityRepo.class),
            mock(KillLogRepo.class),
            constants);
    MatchDomain match = new MatchDomain();
    match.setId(100L);

    mapper.handle(
        match,
        new MatchResponsePlayersInner()
            .accountId(ACCOUNT_ID)
            .personaname(personaname)
            .heroId(1L)
            .playerSlot(0L),
        Map.of());
  }
}
