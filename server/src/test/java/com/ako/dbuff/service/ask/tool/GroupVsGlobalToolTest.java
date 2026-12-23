package com.ako.dbuff.service.ask.tool;

import com.ako.dbuff.service.ask.AskContext;
import com.ako.dbuff.service.ask.tool.GroupVsGlobalTool.GroupFigures;
import com.ako.dbuff.service.constant.ConstantNameResolver;
import com.ako.dbuff.service.constant.NameResolution;
import com.ako.dbuff.service.discord.command.PlayerReferenceResolver;
import com.ako.dbuff.service.discord.command.PlayerReferenceResolver.Resolution;
import com.ako.dbuff.service.discord.command.PlayerReferenceResolver.ResolvedPlayer;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillStatProperties;
import com.ako.dbuff.service.windrun.GlobalSkillStats;
import com.ako.dbuff.service.windrun.GlobalSnapshot;
import com.ako.dbuff.service.windrun.GroupSkillComparison;
import com.ako.dbuff.service.windrun.GroupSkillComparison.Kind;
import com.ako.dbuff.service.windrun.GroupSkillComparison.Request;
import com.ako.dbuff.service.windrun.GroupSkillComparison.Result;
import com.ako.dbuff.service.windrun.GroupSkillComparison.Sort;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GroupVsGlobalToolTest {

  private static final ResolvedPlayer ANNA = new ResolvedPlayer(1L, "Anna");
  private static final ResolvedPlayer BORIS = new ResolvedPlayer(2L, "Boris");
  private static final AskContext CTX = context(List.of(ANNA, BORIS), ANNA);
  private static final GlobalSnapshot SNAPSHOT =
      new GlobalSnapshot("7.40", LocalDate.of(2026, 12, 2), 0);

  private final ObjectMapper json = new ObjectMapper();
  private GlobalSkillStats stats;
  private GroupSkillComparison comparison;
  private ConstantNameResolver resolver;
  private PlayerReferenceResolver players;
  private GroupVsGlobalTool tool;

  private static AskContext context(List<ResolvedPlayer> group, ResolvedPlayer asker) {
    return new AskContext("i", "c", group, asker, LocalDate.of(2026, 12, 23), Set.of(), null);
  }

  @BeforeEach
  void setUp() {
    stats = mock(GlobalSkillStats.class);
    comparison = mock(GroupSkillComparison.class);
    resolver = mock(ConstantNameResolver.class);
    players = mock(PlayerReferenceResolver.class);
    when(stats.snapshot()).thenReturn(Optional.of(SNAPSHOT));
    when(comparison.compare(any())).thenReturn(new Result(List.of(), 4, 2));
    AskToolArgs args = new AskToolArgs(players);
    tool =
        new GroupVsGlobalTool(
            stats,
            comparison,
            new AskConstantNames(resolver, args),
            args,
            new SkillStatProperties());
  }

  private GroupFigures call(String text) throws Exception {
    return call(text, CTX);
  }

  private GroupFigures call(String text, AskContext ctx) throws Exception {
    JsonNode input = json.readTree(text);
    return (GroupFigures) tool.call(input, ctx);
  }

  private Request request() {
    ArgumentCaptor<Request> captor = ArgumentCaptor.forClass(Request.class);
    verify(comparison).compare(captor.capture());
    return captor.getValue();
  }

  private void resolve(String name, long id) {
    when(resolver.resolveAbilities(Set.of(name)))
        .thenReturn(new NameResolution(Set.of(id), Set.of()));
  }

  @Test
  void withoutPlayersItTakesTheWholeFocusGroupNotTheAsker() throws Exception {
    GroupFigures result = call("{\"kind\":\"skills\"}");

    Request request = request();
    assertThat(request.playerIds()).containsExactly(1L, 2L);
    assertThat(request.kind()).isEqualTo(Kind.SKILLS);
    assertThat(request.minGames()).isEqualTo(3);
    assertThat(request.limit()).isEqualTo(10);
    assertThat(request.sort()).isEqualTo(Sort.GAMES);
    assertThat(request.skills()).isEmpty();
    assertThat(result.players()).containsExactly("Anna", "Boris");
    assertThat(result.source()).isEqualTo("windrun.io");
    assertThat(result.patch()).isEqualTo("7.40");
    assertThat(result.dumpDate()).isEqualTo("2026-12-02");
    assertThat(result.groupMonths()).isEqualTo(12);
    assertThat(result.belowMinGames()).isEqualTo(4);
    assertThat(result.withoutGlobal()).isEqualTo(2);
  }

  @Test
  void aNamedPlayerIsCountedAlone() throws Exception {
    when(players.resolve(eq("c"), anyList())).thenReturn(new Resolution(List.of(BORIS), List.of()));

    GroupFigures result = call("{\"kind\":\"pairs\",\"players\":[\"Boris\"]}");

    assertThat(request().playerIds()).containsExactly(2L);
    assertThat(request().kind()).isEqualTo(Kind.PAIRS);
    assertThat(result.players()).containsExactly("Boris");
  }

  @Test
  void oneOrTwoSkillsFilterAndMoreAreRejected() throws Exception {
    resolve("Storm Bolt", 11);
    when(resolver.resolveAbilities(Set.of("Storm Bolt", "Fissure")))
        .thenReturn(new NameResolution(Set.of(11L, 12L), Set.of()));

    call("{\"kind\":\"pairs\",\"skills\":[\"Storm Bolt\",\"Fissure\"],\"sort\":\"below_global\"}");

    assertThat(request().skills()).containsExactlyInAnyOrder(11L, 12L);
    assertThat(request().sort()).isEqualTo(Sort.BELOW_GLOBAL);

    when(resolver.resolveAbilities(Set.of("a", "b", "c")))
        .thenReturn(new NameResolution(Set.of(1L, 2L, 3L), Set.of()));
    assertThatThrownBy(() -> call("{\"kind\":\"pairs\",\"skills\":[\"a\",\"b\",\"c\"]}"))
        .isInstanceOf(AskToolException.class)
        .hasMessageContaining("one or two");
  }

  @Test
  void aSingleSkillFilterIsPassedOn() throws Exception {
    resolve("Storm Bolt", 11);

    call(
        "{\"kind\":\"skills\",\"skills\":[\"Storm Bolt\"],\"min_games\":5,\"limit\":3,"
            + "\"sort\":\"above_global\"}");

    Request request = request();
    assertThat(request.skills()).containsExactly(11L);
    assertThat(request.minGames()).isEqualTo(5);
    assertThat(request.limit()).isEqualTo(3);
    assertThat(request.sort()).isEqualTo(Sort.ABOVE_GLOBAL);
  }

  @Test
  void noSnapshotIsTheSameFailureAsInGlobalSkillStats() {
    when(stats.snapshot()).thenReturn(Optional.empty());

    assertThatThrownBy(() -> call("{\"kind\":\"skills\"}"))
        .isInstanceOf(AskToolException.class)
        .hasMessage("No Windrun dump is loaded, so there are no global figures");
  }

  @Test
  void anEmptyFocusGroupIsRejected() {
    assertThatThrownBy(() -> call("{\"kind\":\"skills\"}", context(List.of(), null)))
        .isInstanceOf(AskToolException.class)
        .hasMessageContaining("focus group is empty");
  }

  @Test
  void badKindSortAndNumbersAreRejected() {
    assertThatThrownBy(() -> call("{\"kind\":\"heroes\"}"))
        .isInstanceOf(AskToolException.class)
        .hasMessageContaining("kind");
    assertThatThrownBy(() -> call("{}")).isInstanceOf(AskToolException.class);
    assertThatThrownBy(() -> call("{\"kind\":\"skills\",\"sort\":\"best\"}"))
        .isInstanceOf(AskToolException.class)
        .hasMessageContaining("sort");
    assertThatThrownBy(() -> call("{\"kind\":\"skills\",\"min_games\":0}"))
        .isInstanceOf(AskToolException.class)
        .hasMessageContaining("min_games");
    assertThatThrownBy(() -> call("{\"kind\":\"skills\",\"limit\":26}"))
        .isInstanceOf(AskToolException.class)
        .hasMessageContaining("limit");
  }
}
