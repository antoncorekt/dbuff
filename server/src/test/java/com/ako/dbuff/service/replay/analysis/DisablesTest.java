package com.ako.dbuff.service.replay.analysis;

import com.ako.dbuff.service.replay.CombatEvent;
import com.ako.dbuff.service.replay.CombatEventKind;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DisablesTest {
  private static CombatEvent modifier(
      CombatEventKind kind, double second, String name, int stun, int duration) {
    return new CombatEvent(kind, second, "", "", name, 0, 0, 0, stun, duration, 0, 0, 0);
  }

  private static CombatEvent add(double second, String name, int stun, int duration) {
    return modifier(CombatEventKind.MODIFIER_ADD, second, name, stun, duration);
  }

  private static double seconds(CombatEvent... events) {
    return Disables.seconds(List.of(events), Disables.CAST_BLOCKING, 0, 10);
  }

  @Test
  void aStunDurationDisablesWhateverTheModifierIsCalled() {
    assertThat(seconds(add(2, "modifier_bashed", 150, 0))).isEqualTo(1.5);
  }

  @Test
  void aNamedDisableLastsItsDurationAndAnotherModifierDoesNot() {
    assertThat(seconds(add(2, "modifier_silence", 0, 300))).isEqualTo(3);
    assertThat(seconds(add(2, "modifier_rooted", 0, 300))).isZero();
  }

  @Test
  void anEarlyRemovalEndsItAndOverlapsCountOnceWithinTheStretch() {
    assertThat(
            seconds(
                add(-1, "modifier_stunned", 300, 0),
                add(1, "modifier_silence", 0, 600),
                modifier(CombatEventKind.MODIFIER_REMOVE, 4, "modifier_silence", 0, 0)))
        .isEqualTo(4);
  }
}
