package com.ako.dbuff.service.replay.analysis.skill;

import com.ako.dbuff.service.replay.ModifierWhitelist;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

class SkillCatalogFileTest {

  private static SkillCatalogFile of(String yaml) {
    return new SkillCatalogFile(
        () -> new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)), "test.yaml");
  }

  @Test
  void entryParametersLieOverTheDefaults() {
    SkillCatalogFile file =
        of(
            """
            parameters: { a: 1, b: 2 }
            entries:
              - key: k
                abilities: [x_skill]
                aspects: [promise]
                parameters: { b: 5 }
            """);

    SkillCatalogEntry entry = file.entries().getFirst();

    assertThat(entry.abilities()).containsExactly("x_skill");
    assertThat(entry.parameter("a", 0)).isEqualTo(1);
    assertThat(entry.parameter("b", 0)).isEqualTo(5);
    assertThat(file.defaults()).containsEntry("b", 2.0);
  }

  @Test
  void theNamesOfAnEntryAreRead() {
    SkillCatalogFile file =
        of(
            """
            entries:
              - key: k
                abilities: [x]
                aspects: [hook]
                names: { hitModifier: modifier_x_2 }
              - key: l
                abilities: [y]
                aspects: [hook]
            """);

    assertThat(file.entries().getFirst().name("hitModifier")).contains("modifier_x_2");
    assertThat(file.entries().getFirst().name("speedAttribute")).isEmpty();
    assertThat(file.entries().getLast().names()).isEmpty();
  }

  @Test
  void aBadOrBlankNameFails() {
    assertThatThrownBy(
            () ->
                of("""
                        entries:
                          - key: k
                            abilities: [x]
                            aspects: [hook]
                            names: { bad: Modifier-X, blank: ' ', absent: }
                        """)
                    .entries())
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("'k' names 'bad' must be a name matching [a-z0-9_]+")
        .hasMessageContaining("'k' names 'blank' must be a name")
        .hasMessageContaining("'k' names 'absent' must be a name");
  }

  @Test
  void theShippedFileLoads() {
    SkillCatalogFile file = new SkillCatalogFile("replay/skills.yaml");

    assertThat(file.entries())
        .extracting(SkillCatalogEntry::key)
        .containsExactly(
            "false_promise",
            "meat_hook",
            "ice_shards",
            "sacred_arrow",
            "spear_of_mars",
            "powershot",
            "kinetic_field",
            "shallow_grave",
            "cold_embrace");
    assertThat(file.entries().getFirst().abilities()).containsExactly("oracle_false_promise");
    assertThat(file.entries())
        .extracting(SkillCatalogEntry::key, SkillCatalogEntry::names)
        .contains(
            tuple("false_promise", Map.of("timerModifier", "modifier_oracle_false_promise_timer")),
            tuple(
                "meat_hook",
                Map.of("hitModifier", "modifier_pudge_meat_hook", "speedAttribute", "hook_speed")),
            tuple(
                "ice_shards",
                Map.of(
                    "radiusAttribute", "shard_width",
                    "speedAttribute", "shard_speed",
                    "durationAttribute", "shard_duration")),
            tuple(
                "sacred_arrow",
                Map.of("speedAttribute", "arrow_speed", "rangeAttribute", "arrow_range")),
            tuple(
                "spear_of_mars",
                Map.of(
                    "hitModifier", "modifier_mars_spear_impale",
                    "speedAttribute", "spear_speed",
                    "rangeAttribute", "spear_range")),
            tuple(
                "powershot",
                Map.of(
                    "speedAttribute", "arrow_speed",
                    "rangeAttribute", "arrow_range",
                    "delayAttribute", "abilitychanneltime")),
            tuple(
                "kinetic_field",
                Map.of(
                    "radiusAttribute", "radius",
                    "durationAttribute", "duration",
                    "delayAttribute", "formation_time",
                    "centreModifier", "modifier_disruptor_kinetic_field")),
            tuple("shallow_grave", Map.of("timerModifier", "modifier_dazzle_shallow_grave")),
            tuple("cold_embrace", Map.of("timerModifier", "modifier_winter_wyvern_cold_embrace")));
  }

  @Test
  void theParserKeepsEveryModifierTheShippedFileNames() {
    List<String> modifiers =
        new SkillCatalogFile("replay/skills.yaml")
            .entries().stream()
                .flatMap(entry -> entry.names().entrySet().stream())
                .filter(name -> name.getKey().endsWith("Modifier"))
                .map(Map.Entry::getValue)
                .toList();

    // No stun duration: a modifier that is not a stun is kept by its name alone.
    assertThat(modifiers)
        .isNotEmpty()
        .allSatisfy(name -> assertThat(ModifierWhitelist.keeps(name, 0)).as(name).isTrue());
  }

  @Test
  void anUnknownFieldFails() {
    assertThatThrownBy(
            () ->
                of("""
                        entries:
                          - key: k
                            abilities: [x]
                            aspects: [promise]
                            colour: red
                        """)
                    .entries())
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("test.yaml");
  }

  @Test
  void everyProblemIsNamed() {
    assertThatThrownBy(
            () ->
                of("""
                        entries:
                          - key: k
                            abilities: [x]
                            aspects: [promise]
                            parameters: { n: -1 }
                          - key: k
                            abilities: [x]
                            aspects: []
                        """)
                    .entries())
        .hasMessageContaining("'k' is listed twice")
        .hasMessageContaining("ability 'x' is listed by more than one entry")
        .hasMessageContaining("'k' lists no aspects")
        .hasMessageContaining("'k' parameters 'n' must be a number of 0 or more");
  }

  @Test
  void aFileWithoutEntriesFails() {
    assertThatThrownBy(() -> of("parameters: { a: 1 }\n").entries())
        .hasMessageContaining("has no entries");
  }
}
