package com.ako.dbuff.service.windrun;

import com.ako.dbuff.service.replay.analysis.skillstat.SkillStatNames;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WindrunWordingTest {
  private static final SkillStatNames NAMES =
      new SkillStatNames() {
        @Override
        public String hero(long heroId) {
          return "Axe";
        }

        @Override
        public String skill(long abilityId) {
          return switch ((int) abilityId) {
            case 1 -> "Storm Bolt";
            case 3 -> "Thunder Clap";
            case 4 -> "Fissure";
            case 5 -> "Blink";
            default -> "Skill " + abilityId;
          };
        }
      };

  private static GlobalSnapshot snapshot(int top) {
    return new GlobalSnapshot("7.40", LocalDate.of(2026, 12, 2), top);
  }

  private static WindrunWording wording(int partners) {
    WindrunProperties properties = new WindrunProperties();
    properties.setBestPartnersShown(partners);
    return new WindrunWording(properties, NAMES);
  }

  @Test
  void aHeroLineHasHeaderWithPatchAndDateAndThousandsSeparators() {
    assertThat(
            wording(3)
                .hero(snapshot(0), 2, Optional.of(new GlobalSkillStat(2, null, 41200, 21424))))
        .containsExactly(
            "All Ability Draft (windrun.io, patch 7.40, dump of 2 Dec 2026):",
            "  Axe: 52% in 41,200 games");
  }

  @Test
  void aHeroOrSkillMissingFromTheDumpSaysSo() {
    assertThat(wording(3).hero(snapshot(0), 2, Optional.empty()))
        .containsExactly(
            "All Ability Draft (windrun.io, patch 7.40, dump of 2 Dec 2026):",
            "  Axe: not in the dump");
    assertThat(wording(3).skill(snapshot(0), 1, Optional.empty(), List.of()))
        .containsExactly(
            "All Ability Draft (windrun.io, patch 7.40, dump of 2 Dec 2026):",
            "  Storm Bolt: not in the dump");
  }

  @Test
  void aSkillListsAtMostTheConfiguredNumberOfPartnersInTheGivenOrder() {
    List<GlobalSkillStat> partners =
        List.of(
            new GlobalSkillStat(1, 3L, 3100, 1891),
            new GlobalSkillStat(1, 4L, 2400, 1416),
            new GlobalSkillStat(1, 5L, 9800, 5684),
            new GlobalSkillStat(1, 6L, 500, 300));
    Optional<GlobalSkillStat> stat = Optional.of(new GlobalSkillStat(1, null, 41200, 22660));

    assertThat(wording(3).skill(snapshot(0), 1, stat, partners))
        .containsExactly(
            "All Ability Draft (windrun.io, patch 7.40, dump of 2 Dec 2026):",
            "  Storm Bolt: 55% in 41,200 games",
            "  Best partners: Thunder Clap 61% in 3,100, Fissure 59% in 2,400, Blink 58% in 9,800");
    assertThat(wording(1).skill(snapshot(0), 1, stat, partners).get(2))
        .isEqualTo("  Best partners: Thunder Clap 61% in 3,100");
  }

  @Test
  void aPartnerIsNamedByTheMemberThatIsNotTheSkill() {
    List<GlobalSkillStat> partners = List.of(new GlobalSkillStat(3, 1L, 3100, 1891));

    assertThat(wording(3).skill(snapshot(0), 1, Optional.empty(), partners).get(2))
        .isEqualTo("  Best partners: Thunder Clap 61% in 3,100");
  }

  @Test
  void noPartnersLeavesTheLineOut() {
    assertThat(
            wording(3)
                .skill(
                    snapshot(0), 1, Optional.of(new GlobalSkillStat(1, null, 100, 50)), List.of()))
        .hasSize(2);
  }

  @Test
  void aStoredPairShowsItsFigure() {
    assertThat(
            wording(3)
                .pair(snapshot(0), 1, 3, Optional.of(new GlobalSkillStat(1, 3L, 3100, 1891)))
                .get(1))
        .isEqualTo("  Storm Bolt with Thunder Clap: 61% in 3,100 games");
  }

  @Test
  void aPairNotStoredInAFullDumpSaysWindrunListsOnlyItsMostPickedPairs() {
    assertThat(wording(3).pair(snapshot(0), 1, 3, Optional.empty()).get(1))
        .isEqualTo(
            "  Storm Bolt with Thunder Clap: no figure in the dump"
                + " (Windrun lists only its most-picked pairs)");
  }

  @Test
  void aPairNotStoredInATrimmedDumpNamesTheLimit() {
    assertThat(wording(3).pair(snapshot(10), 1, 3, Optional.empty()).get(1))
        .isEqualTo(
            "  Storm Bolt with Thunder Clap: no figure in the dump (it keeps only the top 10"
                + " partners of each skill, from Windrun's most-picked pairs)");
  }

  @Test
  void bestPartnersShownMustBeOneToTen() {
    for (int bad : new int[] {0, 11}) {
      WindrunProperties properties = new WindrunProperties();
      properties.setBestPartnersShown(bad);
      assertThatThrownBy(properties::validate)
          .isInstanceOf(IllegalStateException.class)
          .hasMessageContaining("windrun.best-partners-shown");
    }
  }

  @Test
  void theMissingPairExplanationIsExposedForFullAndTrimmedDumps() {
    assertThat(wording(3).missingPair(snapshot(0)))
        .isEqualTo("no figure in the dump (Windrun lists only its most-picked pairs)");
    assertThat(wording(3).missingPair(snapshot(10)))
        .isEqualTo(
            "no figure in the dump (it keeps only the top 10"
                + " partners of each skill, from Windrun's most-picked pairs)");
  }
}
