package com.ako.dbuff.service.draft;

import com.ako.dbuff.dao.model.DbufInstanceConfigDomain;
import com.ako.dbuff.dao.model.PlayerDomain;
import com.ako.dbuff.service.draft.advice.DraftAdvice;
import com.ako.dbuff.service.draft.advice.DraftFiguresLoader;
import com.ako.dbuff.service.draft.advice.DraftPlanner;
import com.ako.dbuff.service.draft.advice.PickScore;
import com.ako.dbuff.service.draft.report.DraftAdviceWording;
import com.ako.dbuff.service.draft.screen.AbilityIconLibrary;
import com.ako.dbuff.service.draft.screen.DraftScreenReader;
import com.ako.dbuff.service.instance.DbufInstanceConfigService;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * What a draft screenshot adds to the scout of it. It never stops that scout: whatever goes wrong
 * here becomes a line of its own.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DraftAdviceService {
  private final DraftAdviceProperties properties;
  private final DbufInstanceConfigService instanceConfigService;
  private final AbilityIconLibrary icons;
  private final DraftIconWarmUp warmUp;
  private final DraftScreenReader reader;
  private final DraftFiguresLoader figuresLoader;
  private final DraftAdviceWording wording;

  /** The players read off the screen who are not ours, and the focus group to scout them for. */
  public record Scouting(Set<Long> focusPlayerIds, List<String> opponents) {}

  /**
   * {@code messages} go before the opponents. {@code scouting} is null when the screen was not
   * read, and then the opponents are scouted from the image.
   */
  public record Advice(List<String> messages, Scouting scouting) {
    public Optional<Scouting> read() {
      return Optional.ofNullable(scouting);
    }
  }

  /** No messages and nothing read when the advice is switched off. */
  public Advice advise(String instanceId, byte[] image) {
    if (!properties.isEnabled()) {
      return new Advice(List.of(), null);
    }
    try {
      Optional<DbufInstanceConfigDomain> instance = instanceConfigService.getDomainById(instanceId);
      if (instance.isEmpty()) {
        // The scout of the opponents reports it.
        return new Advice(List.of(), null);
      }
      return advise(instanceId, instance.get(), image);
    } catch (RuntimeException e) {
      return failed(instanceId, null, e);
    }
  }

  private Advice advise(String instanceId, DbufInstanceConfigDomain instance, byte[] image) {
    // Asks only for what is missing, so an icon that failed once does not stay missing.
    warmUp.loadInBackground();
    if (!icons.ready()) {
      log.warn("No draft advice for instance {}: the skill icons are not loaded", instanceId);
      return notRead(wording.iconsNotReady());
    }
    return switch (reader.read(image, instance.getPlayerIds())) {
      case DraftScreenReader.Refused refused -> {
        log.info("No draft advice for instance {}: {}", instanceId, refused.reason());
        yield notRead(wording.refused(refused.reason()));
      }
      case DraftScreenReader.TooFewSkills tooFew -> {
        log.warn(
            "No draft advice for instance {}: {} skills recognised",
            instanceId,
            tooFew.recognised());
        yield notRead(wording.tooFewSkills(tooFew.recognised()));
      }
      case DraftScreenReader.Read read -> advise(instanceId, instance, read.state());
    };
  }

  private Advice advise(String instanceId, DbufInstanceConfigDomain instance, DraftState state) {
    // A focus player matched despite a misread letter must not be scouted as an opponent.
    Scouting scouting =
        new Scouting(
            instance.getPlayerIds(),
            state.players().stream()
                .filter(player -> player.account().isEmpty())
                .flatMap(player -> player.knownName().stream())
                .toList());
    logUnrecognised(instanceId, state);
    try {
      return switch (figuresLoader.load(state)) {
        case DraftFiguresLoader.Unavailable unavailable -> {
          log.warn("No draft advice for instance {}: {}", instanceId, unavailable.missing());
          yield new Advice(List.of(wording.unavailable(unavailable.missing())), scouting);
        }
        case DraftFiguresLoader.Ready ready -> {
          DraftAdvice advice =
              DraftPlanner.plan(
                  state,
                  ready.figures(),
                  new PickScore.Priors(properties.getPriorGames(), properties.getPriorPairGames()));
          Set<PlayerDomain> focus = instance.getPlayers();
          yield new Advice(
              wording.messages(state, advice, ready.figures(), ready.snapshot(), focus), scouting);
        }
      };
    } catch (RuntimeException e) {
      return failed(instanceId, scouting, e);
    }
  }

  private static void logUnrecognised(String instanceId, DraftState state) {
    long unrecognised =
        state.pool().stream().filter(DraftState.Unrecognised.class::isInstance).count();
    if (unrecognised > 0) {
      log.info("Draft of instance {} read with {} cells not recognised", instanceId, unrecognised);
    }
  }

  private Advice failed(String instanceId, Scouting scouting, RuntimeException cause) {
    log.error(
        "Draft advice failed for instance {}; the opponents are scouted without it",
        instanceId,
        cause);
    return new Advice(List.of(wording.failed()), scouting);
  }

  private static Advice notRead(String line) {
    return new Advice(List.of(line), null);
  }
}
