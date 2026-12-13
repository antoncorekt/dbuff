package com.ako.dbuff.service.replay.report;

import com.ako.dbuff.service.replay.analysis.skill.SkillCatalogEntry;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SkillEffectWordingTest {
  private static final Map<String, String> ASPECTS =
      Map.of("meat_hook", "hook", "ice_shards", "trap", "false_promise", "promise");

  private static String line(
      String key, String hero, String skill, int casts, Map<String, Integer> f) {
    return SkillEffectWording.line(ASPECTS.get(key), key, hero, skill, casts, f).orElseThrow();
  }

  private static SkillCatalogEntry entry(String key, String... aspects) {
    return new SkillCatalogEntry(key, List.of(key), List.of(aspects), Map.of());
  }

  @Test
  void hookLineCountsSeenHooksHitsDarkHitsAndSaves() {
    Map<String, Integer> f =
        Map.of("SEEN_HIT", 7, "SEEN_MISS", 5, "DARK_HIT", 2, "ALLY_SAVE", 1, "NOT_COUNTED", 4);

    assertThat(line("meat_hook", "Pudge", "Meat Hook", 19, f))
        .isEqualTo(
            "Pudge: 12 hooks at seen enemies, 7 hit (58%); 2 hits in the dark; 1 ally saved.");
  }

  @Test
  void hookLineLeavesOutWhatIsZeroAndSaysWhenNoEnemyWasSeen() {
    assertThat(line("meat_hook", "Pudge", "Meat Hook", 3, Map.of("SEEN_HIT", 1)))
        .isEqualTo("Pudge: 1 hook at seen enemies, 1 hit (100%).");
    assertThat(line("meat_hook", "Pudge", "Meat Hook", 3, Map.of("DARK_HIT", 1, "ALLY_SAVE", 2)))
        .isEqualTo("Pudge: no hook at a seen enemy; 1 hit in the dark; 2 allies saved.");
  }

  @Test
  void trapLineOfIceShardsCountsCastsAsAFloorAndNamesTheEstimate() {
    assertThat(line("ice_shards", "Doom", "Ice Shards", 26, Map.of("TRAP", 4, "MISS", 3)))
        .isEqualTo(
            "Doom's Ice Shards trapped an enemy in at least 4 of 26 casts; 3 casts missed a seen"
                + " enemy (the shard centre is estimated).");
    assertThat(line("ice_shards", "Doom", "Ice Shards", 1, Map.of("TRAP", 1)))
        .isEqualTo(
            "Doom's Ice Shards trapped an enemy in at least 1 of 1 cast (the shard centre is"
                + " estimated).");
    assertThat(line("ice_shards", "Doom", "Ice Shards", 26, Map.of("MISS", 1)))
        .isEqualTo(
            "Doom's Ice Shards trapped no enemy that could be told in 26 casts; 1 cast missed a"
                + " seen enemy (the shard centre is estimated).");
  }

  @Test
  void promiseLineTellsSavesImpactAndMissedChances() {
    Map<String, Integer> f = Map.of("SAVE", 3, "IMPACT", 2, "MISSED", 2, "NOT_COUNTED", 5);

    assertThat(line("false_promise", "Sniper", "False Promise", 10, f))
        .isEqualTo(
            "Sniper's False Promise saved 3 allies, 2 more died but dealt damage; 2 chances missed.");
    assertThat(line("false_promise", "Sniper", "False Promise", 10, Map.of("IMPACT", 1)))
        .isEqualTo("Sniper's False Promise saved no ally; 1 ally died but dealt damage.");
    assertThat(line("false_promise", "Lotus", "False Promise", 2, Map.of("MISSED", 1)))
        .isEqualTo("Lotus' False Promise saved no ally; 1 chance missed.");
  }

  @Test
  void saysNothingWhenOnlyNotCountedCastsExistOrTheEntryIsUnknown() {
    assertThat(
            SkillEffectWording.line("hook", "meat_hook", "Pudge", "x", 5, Map.of("NOT_COUNTED", 5)))
        .isEmpty();
    assertThat(SkillEffectWording.line("trap", "ice_shards", "Doom", "x", 5, Map.of())).isEmpty();
    assertThat(SkillEffectWording.line("other", "other", "Doom", "x", 5, Map.of("SAVE", 1)))
        .isEmpty();
    assertThat(SkillEffectWording.line(null, null, "Doom", "x", 5, Map.of())).isEmpty();
  }

  @Test
  void hookLineOfAnotherSkillNamesTheSkillsCasts() {
    String key = "sacred_arrow";
    assertThat(
            SkillEffectWording.line(
                "hook",
                key,
                "Mirana",
                "Sacred Arrow",
                9,
                Map.of("SEEN_HIT", 2, "SEEN_MISS", 6, "DARK_HIT", 1)))
        .contains("Mirana: 8 Sacred Arrow casts at seen enemies, 2 hit (25%); 1 hit in the dark.");
    assertThat(
            SkillEffectWording.line(
                "hook", key, "Mirana", "Sacred Arrow", 1, Map.of("SEEN_MISS", 1)))
        .contains("Mirana: 1 Sacred Arrow cast at seen enemies, 0 hit (0%).");
    assertThat(
            SkillEffectWording.line(
                "hook", key, "Mirana", "Sacred Arrow", 1, Map.of("DARK_HIT", 1)))
        .contains("Mirana: no Sacred Arrow cast at a seen enemy; 1 hit in the dark.");
  }

  @Test
  void trapLineOfAnotherSkillCountsCastsWithNoFloorAndNoEstimate() {
    String key = "kinetic_field";
    assertThat(
            SkillEffectWording.line(
                "trap", key, "Disruptor", "Kinetic Field", 62, Map.of("TRAP", 32, "MISS", 5)))
        .contains(
            "Disruptor's Kinetic Field trapped an enemy in 32 of 62 casts; 5 casts missed a seen"
                + " enemy.");
    assertThat(
            SkillEffectWording.line(
                "trap", key, "Disruptor", "Kinetic Field", 1, Map.of("TRAP", 1)))
        .contains("Disruptor's Kinetic Field trapped an enemy in 1 of 1 cast.");
    assertThat(
            SkillEffectWording.line(
                "trap", key, "Disruptor", "Kinetic Field", 3, Map.of("MISS", 1)))
        .contains(
            "Disruptor's Kinetic Field trapped no enemy that could be told in 3 casts; 1 cast"
                + " missed a seen enemy.");
  }

  @Test
  void theFirstWordedAspectOfTheCatalogEntryWordsTheLine() {
    List<SkillCatalogEntry> entries =
        List.of(entry("meat_hook", "hook"), entry("mixed", "other", "trap", "hook"));

    assertThat(SkillEffectWording.aspect(entries, "mixed")).contains("trap");
    assertThat(SkillEffectWording.aspect(entries, "meat_hook")).contains("hook");
    assertThat(SkillEffectWording.aspect(entries, "not_listed")).isEmpty();
    assertThat(SkillEffectWording.aspect(entries, null)).isEmpty();
  }
}
