package com.ako.dbuff.service.replay.analysis.lane;

import com.ako.dbuff.service.replay.analysis.role.TeamSide;
import com.ako.dbuff.service.replay.map.Zone;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static com.ako.dbuff.service.replay.analysis.lane.LaneTestData.goldSeries;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class TenMinuteGoldTest {
  private final TenMinuteGold ten = new TenMinuteGold(new LaneProperties());

  private static LaneHero hero(long slot, TeamSide team) {
    return new LaneHero(slot, team, Zone.Lane.MID, new LaningWindow(0, 600, LaneEnd.GAME_END));
  }

  private static final LaneHero R1 = hero(0, TeamSide.RADIANT);
  private static final LaneHero R2 = hero(1, TeamSide.RADIANT);
  private static final LaneHero D1 = hero(128, TeamSide.DIRE);

  private static Map<Long, MinuteSeries> gold(long radiant, long dire) {
    return Map.of(0L, goldSeries(radiant, 10), 128L, goldSeries(dire, 10));
  }

  @Test
  void decide_callsALeadAboveTheBandWonAndTheOtherSideLost() {
    TenMinuteGold.Reading won = ten.decide(gold(550, 500), List.of(R1), List.of(D1));
    TenMinuteGold.Reading lost = ten.decide(gold(550, 500), List.of(D1), List.of(R1));

    assertThat(won.result()).isEqualTo(LaneResult.WON);
    assertThat(won.leadPercent()).isCloseTo(10, within(1e-9));
    assertThat(won.average()).isCloseTo(5500, within(1e-9));
    assertThat(lost.result()).isEqualTo(LaneResult.LOST);
    assertThat(lost.leadPercent()).isCloseTo(-10, within(1e-9));
  }

  @Test
  void decide_callsALeadInsideTheBandEven() {
    TenMinuteGold.Reading reading = ten.decide(gold(520, 500), List.of(R1), List.of(D1));

    assertThat(reading.result()).isEqualTo(LaneResult.EVEN);
    assertThat(reading.leadPercent()).isCloseTo(4, within(1e-9));
  }

  @Test
  void decide_usesAveragesPerHeroForTwoAgainstOne() {
    Map<Long, MinuteSeries> series =
        Map.of(0L, goldSeries(500, 10), 1L, goldSeries(300, 10), 128L, goldSeries(400, 10));

    TenMinuteGold.Reading reading = ten.decide(series, List.of(R1, R2), List.of(D1));

    assertThat(reading.average()).isCloseTo(4000, within(1e-9));
    assertThat(reading.result()).isEqualTo(LaneResult.EVEN);
    assertThat(reading.leadPercent()).isCloseTo(0, within(1e-9));
  }

  @Test
  void decide_givesNoVerdictWhenASeriesDoesNotReachTenMinutes() {
    Map<Long, MinuteSeries> series = Map.of(0L, goldSeries(500, 10), 128L, goldSeries(500, 8));

    assertThat(ten.decide(series, List.of(R1), List.of(D1))).isNull();
    assertThat(ten.decide(Map.of(0L, goldSeries(500, 10)), List.of(R1), List.of(D1))).isNull();
  }

  @Test
  void decide_givesNoVerdictWhenTheLowerSideHasNoGold() {
    assertThat(ten.decide(gold(500, 0), List.of(R1), List.of(D1))).isNull();
  }
}
