package com.ako.dbuff.service.draft.report;

import com.ako.dbuff.dao.model.PlayerDomain;
import com.ako.dbuff.service.draft.DraftState;
import com.ako.dbuff.service.draft.DraftState.Player;
import com.ako.dbuff.service.draft.DraftState.PoolCell;
import com.ako.dbuff.service.draft.DraftState.Recognised;
import com.ako.dbuff.service.draft.DraftState.Side;
import com.ako.dbuff.service.draft.DraftState.Unrecognised;
import com.ako.dbuff.service.draft.advice.DraftAdvice;
import com.ako.dbuff.service.draft.advice.DraftAdvice.NextPick;
import com.ako.dbuff.service.draft.advice.DraftAdvice.Pick;
import com.ako.dbuff.service.draft.advice.DraftAdvice.PlayerPlan;
import com.ako.dbuff.service.draft.advice.DraftFigures;
import com.ako.dbuff.service.draft.advice.DraftFiguresLoader;
import com.ako.dbuff.service.draft.advice.TurnOrder;
import com.ako.dbuff.service.draft.screen.DraftScreenLayout;
import com.ako.dbuff.service.draft.screen.DraftScreenReader;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillStatNames;
import com.ako.dbuff.service.windrun.GlobalSkillStat;
import com.ako.dbuff.service.windrun.GlobalSnapshot;
import com.ako.dbuff.service.windrun.WindrunWording;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** The draft advice in words, as Discord messages. */
@Component
@RequiredArgsConstructor
public class DraftAdviceWording {
  // The longest name Steam allows; more is a misread.
  private static final int LONGEST_NAME = 32;
  private static final String BREAK = "\u200B";
  private static final Pattern CONTROL = Pattern.compile("[\\p{Cc}\\p{Cf}\\u2028\\u2029]+");
  private static final Pattern MARKUP = Pattern.compile("[\\\\*_~|`>#\\-\\[\\]()]");
  // What starts a mention, an emoji or a link; a backslash does not stop a ping.
  private static final Pattern REFERENCE = Pattern.compile("[@<:/.]");

  private final WindrunWording windrun;
  private final SkillStatNames names;

  public String refused(DraftScreenReader.Refusal refusal) {
    return noAdvice(
        switch (refusal) {
          case NOT_A_PICTURE -> "the file is not a readable picture";
          case UNSUPPORTED_SHAPE -> "only 16:9 screenshots up to 4320 pixels high are understood";
          case NOT_A_DRAFT_SCREEN -> "this does not look like an Ability Draft screen";
        });
  }

  public String tooFewSkills(int recognised) {
    return noAdvice("only " + recognised + " skills were recognised");
  }

  public String iconsNotReady() {
    return noAdvice("the skill icons are not loaded yet, try again in a few minutes");
  }

  public String unavailable(DraftFiguresLoader.Missing missing) {
    return noAdvice(
        switch (missing) {
          case NO_DUMP -> "no Windrun dump is loaded";
          case NO_PICK_POSITIONS -> "the Windrun dump has no average pick positions";
        });
  }

  public String failed() {
    return noAdvice("it failed, the error is in the server log");
  }

  /** The advice, the players, the skill pool and, when there are any, the threats. */
  public List<String> messages(
      DraftState state,
      DraftAdvice advice,
      DraftFigures figures,
      GlobalSnapshot snapshot,
      Collection<PlayerDomain> focus) {
    List<String> messages = new ArrayList<>();
    messages.add(advice(state, advice, focus));
    messages.add(players(state));
    messages.add(pool(state, figures, snapshot));
    // Without a plan there is nothing that leaves a skill to others.
    if (!advice.players().isEmpty() && !advice.threats().isEmpty()) {
      messages.add(threats(advice.threats(), figures));
    }
    return messages;
  }

  private String advice(DraftState state, DraftAdvice advice, Collection<PlayerDomain> focus) {
    Set<Long> found =
        state.players().stream()
            .map(Player::accountId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
    String missing =
        focus.stream()
            .filter(player -> player.getId() != null && !found.contains(player.getId()))
            .map(player -> escape(player.getName()))
            .sorted()
            .collect(Collectors.joining(", "));
    if (advice.players().isEmpty()) {
      return noAdvice(
          "no focus group player was found on the screen"
              + (missing.isEmpty() ? "" : " (looked for " + missing + ")"));
    }
    List<String> lines = new ArrayList<>();
    lines.add("**Draft advice**");
    advice.players().forEach(plan -> lines.addAll(plan(state, plan)));
    if (!missing.isEmpty()) {
      lines.add("Not found on the screen: " + missing);
    }
    return String.join("\n", lines);
  }

  private List<String> plan(DraftState state, PlayerPlan plan) {
    String who =
        name(state, plan.side(), plan.row())
            + " ("
            + side(plan.side())
            + " "
            + (plan.row() + 1)
            + ")";
    Optional<NextPick> next = plan.nextPick();
    if (next.isEmpty()) {
      return List.of(who + ": nothing left to pick");
    }
    NextPick pick = next.get();
    List<String> lines = new ArrayList<>();
    lines.add(
        who
            + ", turn "
            + pick.turn()
            + ": take **"
            + pick(pick.pick())
            + "**, "
            + reason(pick.reason()));
    if (!pick.alternatives().isEmpty()) {
      lines.add(
          "  Or: "
              + pick.alternatives().stream().map(this::pick).collect(Collectors.joining(", ")));
    }
    if (!plan.later().isEmpty()) {
      lines.add(
          "  Later: "
              + plan.later().stream()
                  .map(later -> "turn " + later.turn() + " " + pick(later.pick()))
                  .collect(Collectors.joining(", ")));
    }
    return lines;
  }

  private static String reason(DraftAdvice.Reason reason) {
    return switch (reason) {
      case GONE_BEFORE_NEXT_TURN -> "the others are expected to take it before the next turn";
      case PAIR -> "it works well with what is already held";
      case PERSONAL -> "the own record with it is better than the global one";
      case STRONGEST -> "it brings the most to the group";
    };
  }

  private String pick(Pick pick) {
    return switch (pick) {
      case Pick.Skill skill ->
          names.skill(skill.skillId()) + (skill.ultimate() ? " (ultimate)" : "");
      case Pick.Hero hero -> names.hero(hero.heroId()) + " (hero)";
    };
  }

  private String players(DraftState state) {
    List<String> lines = new ArrayList<>();
    lines.add("**Players in turn order** (every second round is reversed)");
    // The first round names each player once.
    for (int turn = 1; turn <= state.players().size(); turn++) {
      TurnOrder.Seat seat = TurnOrder.seat(turn, state.firstTurn());
      lines.add(turn + ". " + side(seat.side()) + ": " + name(state, seat.side(), seat.row()));
    }
    return String.join("\n", lines);
  }

  /** In bold for a focus player. */
  private static String name(DraftState state, Side side, int row) {
    Optional<Player> player =
        state.players().stream().filter(p -> p.side() == side && p.row() == row).findFirst();
    String name =
        player
            .flatMap(Player::knownName)
            .map(DraftAdviceWording::escape)
            .orElse("unknown (" + side(side) + " " + (row + 1) + ")");
    return player.filter(p -> p.account().isPresent()).isPresent() ? "**" + name + "**" : name;
  }

  private static String side(Side side) {
    return switch (side) {
      case RADIANT -> "Radiant";
      case DIRE -> "Dire";
    };
  }

  private String pool(DraftState state, DraftFigures figures, GlobalSnapshot snapshot) {
    List<String> lines = new ArrayList<>();
    lines.add("**Skill pool**: win rate and average pick position, best first");
    lines.add(windrun.header(snapshot));
    lines.add("__Regular__");
    lines.addAll(skills(state, figures, false));
    lines.add("__Ultimates__");
    lines.addAll(skills(state, figures, true));
    String unrecognised =
        state.pool().stream()
            .filter(Unrecognised.class::isInstance)
            .map(DraftAdviceWording::place)
            .collect(Collectors.joining("; "));
    if (!unrecognised.isEmpty()) {
      lines.add("Not recognised: " + unrecognised);
    }
    return String.join("\n", lines);
  }

  private List<String> skills(DraftState state, DraftFigures figures, boolean ultimate) {
    Comparator<Long> best =
        Comparator.comparingDouble((Long id) -> winRate(figures, id).orElse(-1.0)).reversed();
    return state.pool().stream()
        .filter(cell -> cell.cell().ultimate() == ultimate)
        .filter(Recognised.class::isInstance)
        .map(cell -> ((Recognised) cell).skillId())
        .sorted(best.thenComparing(names::skill))
        .map(id -> names.skill(id) + ": " + figure(figures, id))
        .toList();
  }

  private static Optional<Double> winRate(DraftFigures figures, long skillId) {
    return Optional.ofNullable(figures.skills().get(skillId))
        .filter(stat -> stat.games() > 0)
        .map(stat -> (double) stat.wins() / stat.games());
  }

  private static String percent(double rate) {
    return Math.round(100 * rate) + "%";
  }

  private static String figure(DraftFigures figures, long skillId) {
    String rate = winRate(figures, skillId).map(DraftAdviceWording::percent).orElse("no win rate");
    String position =
        Optional.ofNullable(figures.skills().get(skillId))
            .map(GlobalSkillStat::avgPickPosition)
            .map(value -> "pick " + String.format(Locale.ENGLISH, "%.1f", value))
            .orElse("no pick position");
    return rate + ", " + position;
  }

  private String threats(List<Pick.Skill> threats, DraftFigures figures) {
    return "**Threats** (strongest free skills that the plan leaves to others): "
        + threats.stream()
            .map(
                skill ->
                    names.skill(skill.skillId())
                        + winRate(figures, skill.skillId())
                            .map(rate -> " " + percent(rate))
                            .orElse(""))
            .collect(Collectors.joining(", "));
  }

  private static String place(PoolCell cell) {
    int index = cell.cell().index();
    int column = index % DraftScreenLayout.CELLS_PER_ROW;
    int half = DraftScreenLayout.CELLS_PER_ROW / 2;
    return (cell.cell().ultimate() ? "ultimate" : "regular")
        + " row "
        + (index / DraftScreenLayout.CELLS_PER_ROW + 1)
        + (column < half ? ", left " : ", right ")
        + (column % half + 1);
  }

  /** A name read off a screen or typed by a person, so that Discord takes it as plain text. */
  public static String escape(String name) {
    String plain = CONTROL.matcher(name).replaceAll(" ");
    if (plain.codePointCount(0, plain.length()) > LONGEST_NAME) {
      plain = plain.substring(0, plain.offsetByCodePoints(0, LONGEST_NAME)) + "…";
    }
    plain = MARKUP.matcher(plain).replaceAll("\\\\$0");
    return REFERENCE.matcher(plain).replaceAll("$0" + BREAK);
  }

  private static String noAdvice(String why) {
    return "No draft advice: " + why + ".";
  }
}
