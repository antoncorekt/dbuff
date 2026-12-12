package com.ako.dbuff.service.player;

import com.ako.dbuff.dao.model.PlayerDomain;
import com.ako.dbuff.dao.repo.PlayerRepo;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The only place a player row is created or linked. Rows are keyed by display name, so saving a
 * fresh entity under a taken name replaces that row, including its Discord link.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PlayerRegistry {

  private final PlayerRepo playerRepo;

  /**
   * Returns the account's player untouched, creating it when unknown.
   *
   * @param personaSupplier display name of a new player, only asked for when one is created
   */
  public PlayerDomain getOrCreate(Long accountId, Supplier<String> personaSupplier) {
    return find(accountId).orElseGet(() -> create(accountId, personaSupplier.get()));
  }

  /**
   * Links the account to the Discord user, dropping the earlier links of both: one Discord user is
   * one player, and {@link PlayerRepo#findByDiscordUserId} fails on two rows.
   *
   * @return the linked player, or empty when the account has no row yet
   */
  @Transactional
  public Optional<PlayerDomain> link(Long accountId, String discordUserId) {
    Optional<PlayerDomain> target = find(accountId);
    target.ifPresent(
        player -> {
          Stream.concat(
                  playerRepo.findAllByDiscordUserId(discordUserId).stream(),
                  playerRepo.findByAccountIds(List.of(accountId)).stream())
              .filter(other -> !other.getName().equals(player.getName()))
              .forEach(
                  other -> {
                    other.setDiscordUserId(null);
                    playerRepo.save(other);
                  });
          player.setDiscordUserId(discordUserId);
          playerRepo.save(player);
        });
    return target;
  }

  /** Earlier renames left some accounts with several rows; the linked one wins. */
  private Optional<PlayerDomain> find(Long accountId) {
    return playerRepo.findByAccountIds(List.of(accountId)).stream()
        .min(Comparator.comparing(player -> player.getDiscordUserId() == null));
  }

  /** A name held by a different account is never repointed to this one. */
  private PlayerDomain create(Long accountId, String persona) {
    String name = persona == null || persona.isBlank() ? "Player_" + accountId : persona;

    Optional<PlayerDomain> sameName = playerRepo.findByName(name);
    if (sameName.isPresent()) {
      PlayerDomain existing = sameName.get();
      if (existing.getId() == null) {
        existing.setId(accountId);
        return playerRepo.save(existing);
      }
      log.info(
          "Name already used by account {}, storing account {} as '{} ({})'",
          existing.getId(),
          accountId,
          name,
          accountId);
      name = name + " (" + accountId + ")";
    }

    return playerRepo.save(PlayerDomain.builder().id(accountId).name(name).build());
  }
}
