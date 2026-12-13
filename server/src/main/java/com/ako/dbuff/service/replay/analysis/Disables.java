package com.ako.dbuff.service.replay.analysis;

import com.ako.dbuff.service.replay.CombatEvent;
import com.ako.dbuff.service.replay.CombatEventKind;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * The stretches in which modifiers held a hero disabled, read from the combat log. A modifier
 * disables when it carries a stun duration, or when the caller names it and it has a duration. The
 * events passed in are one hero's own.
 */
public final class Disables {
  /** The disables that stop a hero from casting; a root does not. */
  public static final Set<String> CAST_BLOCKING =
      Set.of(
          "modifier_stunned",
          "modifier_silence",
          "modifier_silenced",
          "modifier_hexxed",
          "modifier_sleep",
          "modifier_fear",
          "modifier_taunt");

  private static final int CENTISECONDS = 100;

  private Disables() {}

  /** How long the modifier disables, 0 when it is not a disable. */
  public static double length(CombatEvent e, Set<String> named) {
    if (e.kind() != CombatEventKind.MODIFIER_ADD) {
      return 0;
    }
    if (e.aux() > 0) {
      return e.aux() / (double) CENTISECONDS;
    }
    return named.contains(e.inflictor()) && e.aux2() > 0 ? e.aux2() / (double) CENTISECONDS : 0;
  }

  /** When the same modifier was next taken off the hero, or never. */
  public static double removedAt(List<CombatEvent> events, CombatEvent added) {
    return events.stream()
        .filter(
            r ->
                r.kind() == CombatEventKind.MODIFIER_REMOVE
                    && r.inflictor().equals(added.inflictor())
                    && r.gameSecond() >= added.gameSecond())
        .mapToDouble(CombatEvent::gameSecond)
        .min()
        .orElse(Double.POSITIVE_INFINITY);
  }

  /**
   * The time the hero spent disabled in {@code [from, to]}, overlapping disables counted once. A
   * disable that was removed early, by a dispel or by BKB, counts only until it was removed.
   */
  public static double seconds(
      List<CombatEvent> events, Set<String> named, double from, double to) {
    List<double[]> intervals = new ArrayList<>();
    for (CombatEvent e : events) {
      double length = length(e, named);
      if (length <= 0) {
        continue;
      }
      double end = Math.min(e.gameSecond() + length, removedAt(events, e));
      if (e.gameSecond() <= to && end >= from) {
        intervals.add(new double[] {Math.max(from, e.gameSecond()), Math.min(to, end)});
      }
    }
    intervals.sort(Comparator.comparingDouble(i -> i[0]));
    double total = 0;
    double end = Double.NEGATIVE_INFINITY;
    for (double[] i : intervals) {
      double start = Math.max(i[0], end);
      if (i[1] > start) {
        total += i[1] - start;
      }
      end = Math.max(end, i[1]);
    }
    return total;
  }
}
