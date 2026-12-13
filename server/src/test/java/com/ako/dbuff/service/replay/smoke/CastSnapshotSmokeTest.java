package com.ako.dbuff.service.replay.smoke;

import com.ako.dbuff.dao.model.MatchDomain;
import com.ako.dbuff.dao.model.ReplayCastSnapshotDomain;
import com.ako.dbuff.dao.model.ReplayStatus;
import com.ako.dbuff.dao.repo.ReplayCastSnapshotRepo;
import com.ako.dbuff.dao.repo.ReplayParseRunRepo;
import com.ako.dbuff.service.replay.CastSnapshot;
import com.ako.dbuff.service.replay.CastSnapshotCodec;
import com.ako.dbuff.service.replay.ReplayRunService;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.Commit;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

/** Runs a fixture per snapshot skill through the pipeline and counts the casts. */
@Tag("replay")
@EnabledIfEnvironmentVariable(named = "SMOKE_PG_URL", matches = ".+")
@EnabledIfEnvironmentVariable(named = "REPLAY_FIXTURE_DIR", matches = ".+")
@ReplayPipelineTest
class CastSnapshotSmokeTest extends ReplayPipelineFixture {
  private static final int HEROES = 10;

  private static final String UNIT_SKILL = "disruptor_kinetic_field";

  /** The skill's cast range of 900 and a margin for the movement in the cast tick. */
  private static final double UNIT_REACH = 1050;

  /** A player whose controller is briefly missing leaves a cast with nine heroes. */
  private static final double MOSTLY = 0.9;

  /** A player abandons this match, so its casts from that game second on have nine heroes. */
  private static final String MATCH_WITH_ABANDON = "9044256648";

  private static final double ABANDON_SECOND = 3400;

  @Autowired private ReplayRunService runService;
  @Autowired private ReplayCastSnapshotRepo repo;
  @Autowired private ReplayParseRunRepo runRepo;

  @Test
  @Commit
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void castsOfEverySnapshotSkillAreSnapshotted() throws IOException {
    try {
      assertThat(castsOf("9040889566", "pudge_meat_hook")).hasSizeGreaterThanOrEqualTo(30);
      assertThat(castsOf("9037038717", "tusk_ice_shards")).hasSizeGreaterThanOrEqualTo(20);
      assertThat(castsOf("9038725154", "oracle_false_promise")).hasSize(10);
      assertThat(castsOf("9058487700", "mars_spear")).hasSizeGreaterThanOrEqualTo(42);
      assertThat(castsOf("9044256648", "mirana_arrow")).hasSizeGreaterThanOrEqualTo(86);
      assertThat(castsOf("9040892342", "windrunner_powershot")).hasSizeGreaterThanOrEqualTo(69);
      assertThat(castsOf("9051430754", UNIT_SKILL)).hasSizeGreaterThanOrEqualTo(55);
      assertUnits("9051430754");
    } finally {
      // ReplayLoadTest needs an empty replay_parse_run and may run after this class.
      runRepo.deleteAll();
    }
  }

  private List<CastSnapshot> castsOf(String id, String ability) throws IOException {
    MatchDomain match = seedMatch(id);
    assertThat(runService.process(match)).isEqualTo(ReplayStatus.DONE);
    ReplayCastSnapshotDomain stored = repo.findByMatchId(match.getId()).orElseThrow();
    List<CastSnapshot> all = CastSnapshotCodec.decode(stored.getData());
    assertThat(all).hasSize(stored.getSnapshotCount());
    assertThat(all).allMatch(s -> s.heroes().size() <= HEROES);
    assertThat(all)
        .filteredOn(s -> !s.ability().equals(UNIT_SKILL))
        .allMatch(s -> s.units().isEmpty());
    System.out.println(
        "BLOB "
            + id
            + ": "
            + stored.getSnapshotCount()
            + " snapshots, "
            + stored.getData().length
            + " bytes");
    List<CastSnapshot> mine = all.stream().filter(s -> s.ability().equals(ability)).toList();
    assertThat(mine).allMatch(s -> s.heroes().size() >= HEROES - 1);
    double allPresentBefore = id.equals(MATCH_WITH_ABANDON) ? ABANDON_SECOND : Double.MAX_VALUE;
    List<CastSnapshot> whole = mine.stream().filter(s -> s.second() < allPresentBefore).toList();
    assertThat(whole.stream().filter(s -> s.heroes().size() == HEROES).count())
        .as("%s: frames with all ten heroes", id)
        .isGreaterThanOrEqualTo((long) (whole.size() * MOSTLY));
    assertThat(mine).allMatch(s -> s.facing() != CastSnapshot.NO_FACING);
    Map<Double, List<CastSnapshot>> byCast =
        mine.stream().collect(Collectors.groupingBy(CastSnapshot::castSecond));
    System.out.println(
        "CASTS "
            + id
            + " "
            + ability
            + ": "
            + byCast.size()
            + " casts, "
            + mine.size()
            + " frames");
    return byCast.values().stream().map(List::getFirst).toList();
  }

  /** At least 55 casts left a unit, each within reach of where its caster stood. */
  private void assertUnits(String id) {
    ReplayCastSnapshotDomain stored = repo.findByMatchId(Long.parseLong(id)).orElseThrow();
    Map<Double, List<CastSnapshot>> byCast =
        CastSnapshotCodec.decode(stored.getData()).stream()
            .filter(s -> s.ability().equals(UNIT_SKILL))
            .collect(Collectors.groupingBy(CastSnapshot::castSecond));
    SoftAssertions softly = new SoftAssertions();
    int withUnit = 0;
    double farthest = 0;
    for (List<CastSnapshot> cast : byCast.values()) {
      CastSnapshot first = cast.getFirst();
      CastSnapshot.UnitPoint unit =
          cast.stream().flatMap(s -> s.units().stream()).findFirst().orElse(null);
      if (unit == null) {
        continue;
      }
      withUnit++;
      CastSnapshot.HeroPoint caster =
          first.heroes().stream()
              .filter(h -> h.playerId() == first.casterId())
              .findFirst()
              .orElseThrow();
      double distance = Math.hypot(unit.x() - caster.x(), unit.y() - caster.y());
      farthest = Math.max(farthest, distance);
      softly
          .assertThat(distance)
          .as("cast at %s", first.castSecond())
          .isLessThanOrEqualTo(UNIT_REACH);
    }
    System.out.println(
        "UNITS "
            + id
            + ": "
            + withUnit
            + " of "
            + byCast.size()
            + " casts have a unit, farthest "
            + Math.round(farthest));
    softly.assertThat(withUnit).as("casts with a unit").isGreaterThanOrEqualTo(55);
    softly.assertAll();
  }
}
