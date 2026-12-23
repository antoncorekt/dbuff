package com.ako.dbuff.service.ask.tool;

import com.ako.dbuff.service.ask.AskContext;
import com.ako.dbuff.service.ask.tool.GlobalSkillStatsTool.GlobalFigures;
import com.ako.dbuff.service.constant.ConstantNameResolver;
import com.ako.dbuff.service.constant.NameResolution;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillStatNames;
import com.ako.dbuff.service.windrun.GlobalSkillStat;
import com.ako.dbuff.service.windrun.GlobalSkillStats;
import com.ako.dbuff.service.windrun.GlobalSnapshot;
import com.ako.dbuff.service.windrun.WindrunProperties;
import com.ako.dbuff.service.windrun.WindrunWording;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GlobalSkillStatsToolTest {

  private static final AskContext CTX =
      new AskContext("i", "c", List.of(), null, LocalDate.of(2026, 12, 23), Set.of(), null);
  private static final GlobalSnapshot SNAPSHOT =
      new GlobalSnapshot("7.40", LocalDate.of(2026, 12, 2), 10);

  private final ObjectMapper json = new ObjectMapper();
  private GlobalSkillStats stats;
  private ConstantNameResolver resolver;
  private GlobalSkillStatsTool tool;

  @BeforeEach
  void setUp() {
    stats = mock(GlobalSkillStats.class);
    resolver = mock(ConstantNameResolver.class);
    when(stats.snapshot()).thenReturn(Optional.of(SNAPSHOT));
    when(resolver.resolveHeroes(Set.of("Axe")))
        .thenReturn(new NameResolution(Set.of(2L), Set.of()));
    resolve("Storm Bolt", 1);
    resolve("Thunder Clap", 3);
    resolve("Fissure", 4);
    SkillStatNames names =
        new SkillStatNames() {
          @Override
          public String hero(long heroId) {
            return "Axe";
          }

          @Override
          public String skill(long id) {
            return switch ((int) id) {
              case 1 -> "Storm Bolt";
              case 3 -> "Thunder Clap";
              case 4 -> "Fissure";
              default -> "Skill " + id;
            };
          }
        };
    WindrunProperties properties = new WindrunProperties();
    AskToolArgs args = new AskToolArgs(null);
    tool =
        new GlobalSkillStatsTool(
            stats,
            new AskConstantNames(resolver, args),
            names,
            new WindrunWording(properties, names),
            args);
  }

  private void resolve(String name, long id) {
    when(resolver.resolveAbilities(Set.of(name)))
        .thenReturn(new NameResolution(Set.of(id), Set.of()));
  }

  private GlobalFigures call(String text) throws Exception {
    JsonNode input = json.readTree(text);
    return (GlobalFigures) tool.call(input, CTX);
  }

  @Test
  void aHeroCarriesSourcePatchDateScopeAndItsFigure() throws Exception {
    when(stats.hero(2)).thenReturn(Optional.of(new GlobalSkillStat(2, null, 40000, 20800)));

    GlobalFigures result = call("{\"mode\":\"hero\",\"hero\":\"Axe\"}");

    assertThat(result.source()).isEqualTo("windrun.io");
    assertThat(result.patch()).isEqualTo("7.40");
    assertThat(result.dumpDate()).isEqualTo("2026-12-02");
    assertThat(result.scope()).contains("worldwide").contains("not this group's");
    assertThat(result.subject().name()).isEqualTo("Axe");
    assertThat(result.subject().games()).isEqualTo(40000);
    assertThat(result.subject().winRate()).isEqualTo(0.52);
    assertThat(result.bestPartners()).isEmpty();
    assertThat(result.note()).isNull();
  }

  @Test
  void aSkillListsItsPartnersInTheGivenOrderWithTheDefaultLimit() throws Exception {
    when(stats.skill(1)).thenReturn(Optional.of(new GlobalSkillStat(1, null, 41200, 22660)));
    when(stats.bestPartners(1, 5))
        .thenReturn(
            List.of(
                new GlobalSkillStat(1, 3L, 3100, 1891), new GlobalSkillStat(4, 1L, 2400, 1416)));

    GlobalFigures result = call("{\"mode\":\"skill\",\"skill\":\"Storm Bolt\"}");

    assertThat(result.subject().name()).isEqualTo("Storm Bolt");
    assertThat(result.bestPartners())
        .extracting(GlobalSkillStatsTool.Figure::name)
        .containsExactly("Thunder Clap", "Fissure");
    assertThat(result.bestPartners().get(0).winRate()).isEqualTo(1891.0 / 3100);
  }

  @Test
  void theLimitIsPassedOn() throws Exception {
    when(stats.skill(1)).thenReturn(Optional.of(new GlobalSkillStat(1, null, 10, 5)));

    call("{\"mode\":\"skill\",\"skill\":\"Storm Bolt\",\"limit\":2}");

    verify(stats).bestPartners(1, 2);
  }

  @Test
  void limitOutsideOneToTwentyIsRejected() {
    for (String bad : List.of("0", "21")) {
      assertThatThrownBy(
              () -> call("{\"mode\":\"skill\",\"skill\":\"Storm Bolt\",\"limit\":" + bad + "}"))
          .isInstanceOf(AskToolException.class)
          .hasMessageContaining("limit");
    }
  }

  @Test
  void aPairIsFoundInBothOrders() throws Exception {
    when(resolver.resolveAbilities(Set.of("Storm Bolt", "Thunder Clap")))
        .thenReturn(new NameResolution(Set.of(1L, 3L), Set.of()));
    when(stats.pair(anyLong(), anyLong())).thenReturn(Optional.empty());
    when(stats.pair(1, 3)).thenReturn(Optional.of(new GlobalSkillStat(1, 3L, 3100, 1891)));
    when(stats.pair(3, 1)).thenReturn(Optional.of(new GlobalSkillStat(1, 3L, 3100, 1891)));

    GlobalFigures result = call("{\"mode\":\"pair\",\"skills\":[\"Thunder Clap\",\"Storm Bolt\"]}");

    assertThat(result.subject().games()).isEqualTo(3100);
    assertThat(result.subject().name()).contains("Storm Bolt").contains("Thunder Clap");
    assertThat(result.note()).isNull();
  }

  @Test
  void aPairNotKeptHasNullFigureAndTheWordingExplanation() throws Exception {
    when(resolver.resolveAbilities(Set.of("Storm Bolt", "Fissure")))
        .thenReturn(new NameResolution(Set.of(1L, 4L), Set.of()));
    when(stats.pair(anyLong(), anyLong())).thenReturn(Optional.empty());

    GlobalFigures result = call("{\"mode\":\"pair\",\"skills\":[\"Storm Bolt\",\"Fissure\"]}");

    assertThat(result.subject()).isNull();
    assertThat(result.note())
        .isEqualTo(
            "no figure in the dump (it keeps only the top 10"
                + " partners of each skill, from Windrun's most-picked pairs)");
  }

  @Test
  void aSubjectNotInTheDumpIsANullFigureWithANote() throws Exception {
    when(stats.hero(2)).thenReturn(Optional.empty());
    when(stats.skill(1)).thenReturn(Optional.empty());
    when(stats.bestPartners(anyLong(), anyInt())).thenReturn(List.of());

    GlobalFigures hero = call("{\"mode\":\"hero\",\"hero\":\"Axe\"}");
    GlobalFigures skill = call("{\"mode\":\"skill\",\"skill\":\"Storm Bolt\"}");

    assertThat(hero.subject()).isNull();
    assertThat(hero.note()).isEqualTo("not in the dump");
    assertThat(skill.subject()).isNull();
    assertThat(skill.note()).isEqualTo("not in the dump");
    assertThat(skill.patch()).isEqualTo("7.40");
  }

  @Test
  void withoutASnapshotItSaysNoDumpIsLoaded() {
    when(stats.snapshot()).thenReturn(Optional.empty());

    assertThatThrownBy(() -> call("{\"mode\":\"hero\",\"hero\":\"Axe\"}"))
        .isInstanceOf(AskToolException.class)
        .hasMessage("No Windrun dump is loaded, so there are no global figures");
  }

  @Test
  void anUnknownNameCarriesTheSuggestion() {
    when(resolver.resolveAbilities(Set.of("Stormbolt")))
        .thenReturn(new NameResolution(Set.of(), Set.of("Stormbolt")));
    when(resolver.suggestAbility("Stormbolt")).thenReturn(Optional.of("Storm Bolt"));

    assertThatThrownBy(() -> call("{\"mode\":\"skill\",\"skill\":\"Stormbolt\"}"))
        .isInstanceOf(AskToolException.class)
        .hasMessageContaining("Stormbolt")
        .hasMessageContaining("did you mean Storm Bolt");
  }

  @Test
  void aPairWithOneSkillIsRejected() {
    when(resolver.resolveAbilities(Set.of("Storm Bolt")))
        .thenReturn(new NameResolution(Set.of(1L), Set.of()));

    assertThatThrownBy(() -> call("{\"mode\":\"pair\",\"skills\":[\"Storm Bolt\"]}"))
        .isInstanceOf(AskToolException.class)
        .hasMessageContaining("exactly two");
  }

  @Test
  void aBadModeIsRejected() {
    assertThatThrownBy(() -> call("{\"mode\":\"hero_skill\"}"))
        .isInstanceOf(AskToolException.class)
        .hasMessageContaining("mode must be one of");
  }
}
