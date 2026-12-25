package com.ako.dbuff.service.draft.screen;

import com.ako.dbuff.service.discord.command.SkillNameIndex;
import com.ako.dbuff.service.replay.report.chart.SkillIconImages;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** The signatures of the icons of all hero skills, to compare the cells of a board with. */
@Slf4j
@Component
public class AbilityIconLibrary {
  private static final int AT_ONCE = 8;
  private static final Duration LOAD_LIMIT = Duration.ofSeconds(90);
  private static final int READY_PERCENT = 95;
  private static final int LOGGED_IDS = 20;

  private final HeroSkillLookup lookup;
  private final SkillNameIndex skillNames;
  private final SkillIconImages icons;
  private final Duration loadLimit;
  private final Map<Long, IconSignature> signatures = new ConcurrentHashMap<>();
  private volatile Set<Long> wanted = Set.of();

  @Autowired
  public AbilityIconLibrary(
      HeroSkillLookup lookup, SkillNameIndex skillNames, SkillIconImages icons) {
    this(lookup, skillNames, icons, LOAD_LIMIT);
  }

  AbilityIconLibrary(
      HeroSkillLookup lookup,
      SkillNameIndex skillNames,
      SkillIconImages icons,
      Duration loadLimit) {
    this.lookup = lookup;
    this.skillNames = skillNames;
    this.icons = icons;
    this.loadLimit = loadLimit;
  }

  /**
   * Loads the icons that are not here yet and returns within the time limit. An icon that failed or
   * came too late is asked for again by the next call.
   */
  public synchronized void load() {
    wanted = lookup.read().all();
    // A skill that left the constants would only take a cell's lead away from its successor.
    signatures.keySet().retainAll(wanted);
    List<Callable<Void>> downloads =
        wanted.stream()
            .filter(id -> !signatures.containsKey(id))
            .<Callable<Void>>map(
                id ->
                    () -> {
                      signature(id).ifPresent(signature -> signatures.put(id, signature));
                      return null;
                    })
            .toList();
    if (downloads.isEmpty()) {
      return;
    }
    run(downloads);
    List<Long> missing =
        wanted.stream().filter(id -> !signatures.containsKey(id)).sorted().toList();
    if (!missing.isEmpty()) {
      log.warn(
          "{} of {} skill icons are missing, first skill ids {}; those skills are not recognised"
              + " until a later load gets them",
          missing.size(),
          wanted.size(),
          missing.stream().limit(LOGGED_IDS).toList());
    }
  }

  /** Whether enough of the skills have a signature to read a board. */
  public boolean ready() {
    Set<Long> skills = wanted;
    long loaded = skills.stream().filter(signatures::containsKey).count();
    return !skills.isEmpty() && loaded * 100 >= (long) skills.size() * READY_PERCENT;
  }

  /** By skill id. */
  public Map<Long, IconSignature> signatures() {
    return Map.copyOf(signatures);
  }

  private void run(List<Callable<Void>> downloads) {
    // Not closed by try-with-resources: that would wait for a download that outlives the limit.
    ExecutorService pool = Executors.newFixedThreadPool(AT_ONCE);
    try {
      for (Future<Void> download :
          pool.invokeAll(downloads, loadLimit.toMillis(), TimeUnit.MILLISECONDS)) {
        if (download.state() == Future.State.FAILED) {
          throw new IllegalStateException("Loading a skill icon failed", download.exceptionNow());
        }
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    } finally {
      pool.shutdownNow();
    }
  }

  /** Empty when there is no icon now or it has nothing to compare. */
  private Optional<IconSignature> signature(long skillId) {
    return skillNames.internalName(skillId).flatMap(icons::ability).flatMap(this::decode);
  }

  private Optional<IconSignature> decode(byte[] png) {
    try {
      return Optional.ofNullable(ImageIO.read(new ByteArrayInputStream(png)))
          .flatMap(IconSignature::of);
    } catch (IOException e) {
      // The bytes are a PNG that SkillIconImages wrote itself.
      throw new UncheckedIOException(e);
    }
  }
}
