package com.ako.dbuff.service.windrun;

import com.ako.dbuff.service.replay.analysis.skillstat.SkillStatNames;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Words the global (Windrun) figures as the lines that follow our own in {@code /skills}. */
@Component
@RequiredArgsConstructor
public class WindrunWording {
  private static final DateTimeFormatter DATE =
      DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

  private final WindrunProperties properties;
  private final SkillStatNames names;

  public int partnersShown() {
    return properties.getBestPartnersShown();
  }

  public List<String> hero(GlobalSnapshot snapshot, long heroId, Optional<GlobalSkillStat> stat) {
    return List.of(header(snapshot), single(names.hero(heroId), stat));
  }

  public List<String> skill(
      GlobalSnapshot snapshot,
      long skillId,
      Optional<GlobalSkillStat> stat,
      List<GlobalSkillStat> partners) {
    List<String> lines = new ArrayList<>();
    lines.add(header(snapshot));
    lines.add(single(names.skill(skillId), stat));
    List<String> shown =
        partners.stream()
            .limit(properties.getBestPartnersShown())
            .map(p -> names.skill(other(p, skillId)) + " " + figure(p))
            .toList();
    if (!shown.isEmpty()) {
      lines.add("  Best partners: " + String.join(", ", shown));
    }
    return lines;
  }

  public List<String> pair(
      GlobalSnapshot snapshot, long first, long second, Optional<GlobalSkillStat> stat) {
    String label = "  " + names.skill(first) + " with " + names.skill(second) + ": ";
    String text = stat.map(s -> figure(s) + " games").orElseGet(() -> missingPair(snapshot));
    return List.of(header(snapshot), label + text);
  }

  /** Names the source, the patch and the date of the figures that follow. */
  public String header(GlobalSnapshot snapshot) {
    return "All Ability Draft (windrun.io, patch "
        + snapshot.patch()
        + ", dump of "
        + DATE.format(snapshot.snapshotDate())
        + "):";
  }

  private static String single(String name, Optional<GlobalSkillStat> stat) {
    return "  " + name + ": " + stat.map(s -> figure(s) + " games").orElse("not in the dump");
  }

  private static String figure(GlobalSkillStat stat) {
    long percent = Math.round(100.0 * stat.wins() / stat.games());
    return percent + "% in " + String.format(Locale.ENGLISH, "%,d", stat.games());
  }

  private static long other(GlobalSkillStat pair, long skillId) {
    return pair.firstId() == skillId ? pair.secondId() : pair.firstId();
  }

  /** Why a pair has no figure: the dump keeps only Windrun's most-picked pairs. */
  public String missingPair(GlobalSnapshot snapshot) {
    int topPairsPerSkill = snapshot.topPairsPerSkill();
    if (topPairsPerSkill > 0) {
      return "no figure in the dump (it keeps only the top "
          + topPairsPerSkill
          + " partners of each skill, from Windrun's most-picked pairs)";
    }
    return "no figure in the dump (Windrun lists only its most-picked pairs)";
  }
}
