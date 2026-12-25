package com.ako.dbuff.service.draft.report;

import com.ako.dbuff.dao.model.PlayerDomain;
import com.ako.dbuff.service.draft.DraftState;
import com.ako.dbuff.service.draft.DraftState.Cell;
import com.ako.dbuff.service.draft.DraftState.Player;
import com.ako.dbuff.service.draft.DraftState.PoolCell;
import com.ako.dbuff.service.draft.DraftState.Recognised;
import com.ako.dbuff.service.draft.DraftState.Side;
import com.ako.dbuff.service.draft.DraftState.Unrecognised;
import com.ako.dbuff.service.draft.advice.DraftAdvice;
import com.ako.dbuff.service.draft.advice.DraftAdvice.NextPick;
import com.ako.dbuff.service.draft.advice.DraftAdvice.Pick;
import com.ako.dbuff.service.draft.advice.DraftAdvice.PlannedPick;
import com.ako.dbuff.service.draft.advice.DraftAdvice.PlayerPlan;
import com.ako.dbuff.service.draft.advice.DraftFigures;
import com.ako.dbuff.service.draft.screen.DraftScreenReader;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillStatNames;
import com.ako.dbuff.service.windrun.GlobalSkillStat;
import com.ako.dbuff.service.windrun.GlobalSnapshot;
import com.ako.dbuff.service.windrun.WindrunProperties;
import com.ako.dbuff.service.windrun.WindrunWording;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

class DraftAdviceWordingTest {

  private static final long ANTON = 7L;
  private static final PlayerDomain FOCUS = PlayerDomain.builder().id(ANTON).name("Anton").build();

  private final SkillStatNames names =
      new SkillStatNames() {
        @Override
        public String hero(long heroId) {
          return "Hero " + heroId;
        }

        @Override
        public String skill(long abilityId) {
          return "Skill " + abilityId;
        }
      };
  private final DraftAdviceWording wording =
      new DraftAdviceWording(new WindrunWording(new WindrunProperties(), names), names);

  private final DraftFigures figures =
      new DraftFigures(
          Map.of(
              100L, new GlobalSkillStat(100, null, 100, 40, 12.0),
              101L, new GlobalSkillStat(101, null, 100, 60, 4.25),
              200L, new GlobalSkillStat(200, null, 100, 55, null)),
          Map.of(),
          Map.of(),
          Map.of(),
          Map.of());
  private final List<PoolCell> pool =
      List.of(
          new Recognised(new Cell(false, 0), 100, 1),
          new Recognised(new Cell(false, 1), 101, 1),
          new Recognised(new Cell(false, 2), 102, 1),
          new Recognised(new Cell(true, 0), 200, 1),
          new Unrecognised(new Cell(false, 9)),
          new Unrecognised(new Cell(true, 11)));

  private static DraftState state(List<PoolCell> pool, String focusName, Long account) {
    List<Player> players = new ArrayList<>();
    for (Side side : Side.values()) {
      for (int row = 0; row < 5; row++) {
        boolean focus = side == Side.DIRE && row == 0;
        players.add(
            new Player(
                side, row, focus ? focusName : null, focus ? account : null, List.of(), null));
      }
    }
    return new DraftState(pool, players, Side.DIRE);
  }

  private List<String> messages(DraftState state, DraftAdvice advice) {
    return wording.messages(
        state,
        advice,
        figures,
        new GlobalSnapshot("7.39", LocalDate.of(2026, 12, 23), 0),
        List.of(FOCUS));
  }

  private static DraftAdvice advice(NextPick next, List<PlannedPick> later) {
    return new DraftAdvice(List.of(new PlayerPlan(Side.DIRE, 0, ANTON, next, later)), List.of());
  }

  @ParameterizedTest
  @CsvSource({
    "GONE_BEFORE_NEXT_TURN, the others are expected to take it before the next turn",
    "PAIR, it works well with what is already held",
    "PERSONAL, the own record with it is better than the global one",
    "STRONGEST, it brings the most to the group"
  })
  void advice_saysTheReasonInFourLinesAtMost(DraftAdvice.Reason reason, String words) {
    NextPick next =
        new NextPick(
            1,
            new Pick.Skill(200, true),
            reason,
            List.of(new Pick.Skill(101, false), new Pick.Hero(1)));
    List<PlannedPick> later = List.of(new PlannedPick(20, new Pick.Skill(100, false)));

    String message = messages(state(pool, "Anton", ANTON), advice(next, later)).getFirst();

    assertThat(message)
        .isEqualTo(
            "**Draft advice**\n"
                + "**Anton** (Dire 1), turn 1: take **Skill 200 (ultimate)**, "
                + words
                + "\n  Or: Skill 101, Hero 1 (hero)\n  Later: turn 20 Skill 100");
  }

  @Test
  void advice_playerWithNothingLeft_isOneLine() {
    String message = messages(state(pool, "Anton", ANTON), advice(null, List.of())).getFirst();

    assertThat(message).isEqualTo("**Draft advice**\n**Anton** (Dire 1): nothing left to pick");
  }

  @Test
  void advice_noFocusPlayerOnScreen_isOneLineAndTheRestStays() {
    List<String> messages =
        messages(
            state(pool, null, null),
            new DraftAdvice(List.of(), List.of(new Pick.Skill(101, false))));

    assertThat(messages).hasSize(3);
    assertThat(messages.getFirst())
        .isEqualTo(
            "No draft advice: no focus group player was found on the screen (looked for Anton).");
  }

  @Test
  void advice_someFocusMembersMissing_areNamed() {
    DraftState state = state(pool, "Anton", ANTON);

    String message =
        wording
            .messages(
                state,
                advice(null, List.of()),
                figures,
                new GlobalSnapshot("7.39", LocalDate.of(2026, 12, 23), 0),
                List.of(FOCUS, PlayerDomain.builder().id(8L).name("Boris").build()))
            .getFirst();

    assertThat(message).endsWith("\nNot found on the screen: Boris");
  }

  @Test
  void players_areInTurnOrderWithFocusInBold() {
    String message = messages(state(pool, "Anton", ANTON), advice(null, List.of())).get(1);

    assertThat(message)
        .startsWith(
            "**Players in turn order** (every second round is reversed)\n"
                + "1. Dire: **Anton**\n"
                + "2. Radiant: unknown (Radiant 1)\n"
                + "3. Dire: unknown (Dire 2)\n")
        .endsWith("10. Radiant: unknown (Radiant 5)");
  }

  @Test
  void pool_isGroupedBestFirstWithTheSourceNamedOnce() {
    List<String> messages =
        messages(
            state(pool, "Anton", ANTON),
            new DraftAdvice(
                advice(null, List.of()).players(), List.of(new Pick.Skill(101, false))));

    assertThat(messages.get(2))
        .isEqualTo(
            "**Skill pool**: win rate and average pick position, best first\n"
                + "All Ability Draft (windrun.io, patch 7.39, dump of 23 Dec 2026):\n"
                + "__Regular__\n"
                + "Skill 101: 60%, pick 4.3\n"
                + "Skill 100: 40%, pick 12.0\n"
                + "Skill 102: no win rate, no pick position\n"
                + "__Ultimates__\n"
                + "Skill 200: 55%, no pick position\n"
                + "Not recognised: regular row 2, right 1; ultimate row 2, right 3");
    assertThat(String.join("\n", messages)).containsOnlyOnce("windrun.io");
    assertThat(messages.get(3))
        .isEqualTo(
            "**Threats** (strongest free skills that the plan leaves to others): Skill 101 60%");
  }

  @ParameterizedTest
  @CsvSource({"@everyone", "@here", "<@123456>", "<@&99>", "https://example.com", "discord.gg/abc"})
  void names_cannotPingOrLink(String name) {
    String all = String.join("\n", messages(state(pool, name, ANTON), advice(null, List.of())));

    // Each mention and link is broken right after what starts it.
    assertThat(all).doesNotContain(name).doesNotContainPattern("[@<](?!\u200B)|://|\\.gg/");
  }

  @Test
  void names_cannotBreakTheFormatting() {
    String message =
        messages(state(pool, "**a_b`c\nd||", ANTON), advice(null, List.of())).getFirst();

    assertThat(message)
        .isEqualTo("**Draft advice**\n**\\*\\*a\\_b\\`c d\\|\\|** (Dire 1): nothing left to pick");
  }

  @Test
  void names_longOnes_areCut() {
    String message =
        messages(state(pool, "ы".repeat(200), ANTON), advice(null, List.of())).getFirst();

    assertThat(message).contains("**" + "ы".repeat(32) + "…**").doesNotContain("ы".repeat(33));
  }

  @ParameterizedTest
  @EnumSource(DraftScreenReader.Refusal.class)
  void refusals_haveALine(DraftScreenReader.Refusal refusal) {
    assertThat(wording.refused(refusal)).startsWith("No draft advice: ").doesNotContain("\n");
  }
}
