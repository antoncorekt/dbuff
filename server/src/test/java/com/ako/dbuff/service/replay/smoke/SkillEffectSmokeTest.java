package com.ako.dbuff.service.replay.smoke;

import com.ako.dbuff.dao.model.MatchDomain;
import com.ako.dbuff.dao.model.ReplayStatus;
import com.ako.dbuff.dao.model.SkillEffectDomain;
import com.ako.dbuff.dao.repo.ReplayParseRunRepo;
import com.ako.dbuff.dao.repo.SkillEffectRepo;
import com.ako.dbuff.service.replay.ReplayRunService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.Commit;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs the fixtures where Sniper has False Promise, Pudge has Meat Hook, Doom has Ice Shards and
 * heroes have Sacred Arrow, Spear of Mars, Powershot, Kinetic Field and Cold Embrace, and checks
 * the rows. No fixture has Shallow Grave.
 */
@Tag("replay")
@EnabledIfEnvironmentVariable(named = "SMOKE_PG_URL", matches = ".+")
@EnabledIfEnvironmentVariable(named = "REPLAY_FIXTURE_DIR", matches = ".+")
@ReplayPipelineTest
class SkillEffectSmokeTest extends ReplayPipelineFixture {
  private static final String PROMISE = "false_promise";
  private static final long SNIPER_SLOT = 0;
  private static final int CASTS = 10;
  private static final String PROMISE_FIGURES =
      """
      {"SAVE": 1, "IMPACT": 2, "NOT_COUNTED": 7, "MISSED": 2}
      """;
  private static final String EMBRACE = "cold_embrace";
  private static final long WYVERN_SLOT = 132;
  private static final int EMBRACE_MIN_CASTS = 21;
  private static final String HOOK = "meat_hook";
  private static final long PUDGE_SLOT = 131;
  private static final long RUBICK_SLOT = 1;
  private static final int PUDGE_CASTS = 38;
  private static final String PUDGE_FIGURES =
      """
      {"SEEN_HIT": 16, "DARK_HIT": 0, "SEEN_MISS": 16, "ALLY_SAVE": 0, "NOT_COUNTED": 6,
       "accuracy": 50}
      """;
  private static final int RUBICK_CASTS = 2;
  private static final String RUBICK_FIGURES =
      """
      {"SEEN_HIT": 0, "DARK_HIT": 0, "SEEN_MISS": 2, "ALLY_SAVE": 0, "NOT_COUNTED": 0,
       "accuracy": 0}
      """;
  private static final String SHARDS = "ice_shards";
  private static final long DOOM_SLOT = 131;
  private static final int DOOM_CASTS = 26;
  private static final String DOOM_FIGURES =
      """
      {"TRAP": 1, "MISS": 16, "NOT_COUNTED": 9}
      """;
  private static final String FIELD = "kinetic_field";
  private static final long FIELD_SLOT = 128;
  private static final int FIELD_MIN_CASTS = 55;

  @Autowired private ReplayRunService runService;
  @Autowired private SkillEffectRepo repo;
  @Autowired private ReplayParseRunRepo runRepo;

  @Test
  @Commit
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void sniperPromisesAreAllJudged() throws IOException {
    try {
      MatchDomain match = seedMatch("9038725154");
      assertThat(runService.process(match)).isEqualTo(ReplayStatus.DONE);

      SkillEffectDomain row = row(match, SNIPER_SLOT, PROMISE);
      JsonNode figures = new ObjectMapper().readTree(row.getFigures());

      System.out.println("SKILL EFFECTS 9038725154 sniper: " + row.getFigures());
      assertThat(row.getCastCount()).isEqualTo(CASTS);
      assertThat(figures).isEqualTo(new ObjectMapper().readTree(PROMISE_FIGURES));
    } finally {
      // ReplayLoadTest needs an empty replay_parse_run and may run after this class.
      runRepo.deleteAll();
    }
  }

  @Test
  @Commit
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void coldEmbracesAreAllJudged() throws IOException {
    try {
      MatchDomain match = seedMatch("9040892342");
      assertThat(runService.process(match)).isEqualTo(ReplayStatus.DONE);

      SkillEffectDomain row = row(match, WYVERN_SLOT, EMBRACE);
      JsonNode figures = new ObjectMapper().readTree(row.getFigures());

      System.out.println("SKILL EFFECTS 9040892342 " + EMBRACE + ": " + row.getFigures());
      System.out.println("SKILL EFFECTS 9040892342 " + EMBRACE + " details: " + row.getDetails());
      assertThat(row.getCastCount()).isGreaterThanOrEqualTo(EMBRACE_MIN_CASTS);
      int judged =
          Stream.of("SAVE", "IMPACT", "NOT_COUNTED")
              .mapToInt(outcome -> figures.get(outcome).asInt())
              .sum();
      assertThat(judged).isEqualTo(row.getCastCount());
    } finally {
      runRepo.deleteAll();
    }
  }

  @Test
  @Commit
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void pudgeHooksAreJudgedAndRubickHasHisTwo() throws IOException {
    try {
      MatchDomain match = seedMatch("9040889566");
      assertThat(runService.process(match)).isEqualTo(ReplayStatus.DONE);

      SkillEffectDomain pudge = hookRow(match, PUDGE_SLOT);
      JsonNode figures = new ObjectMapper().readTree(pudge.getFigures());

      System.out.println("SKILL EFFECTS 9040889566 pudge: " + pudge.getFigures());
      assertThat(pudge.getCastCount()).isEqualTo(PUDGE_CASTS);
      assertThat(figures).isEqualTo(new ObjectMapper().readTree(PUDGE_FIGURES));
      for (JsonNode row : new ObjectMapper().readTree(pudge.getDetails())) {
        boolean noFrameDarkHit =
            "DARK_HIT".equals(row.get("outcome").asText()) && row.get("numbers").has("noSnapshot");
        assertThat(noFrameDarkHit)
            .as("dark hit without a frame at %s", row.get("second"))
            .isFalse();
      }
      SkillEffectDomain rubick = hookRow(match, RUBICK_SLOT);
      assertThat(rubick.getCastCount()).isEqualTo(RUBICK_CASTS);
      assertThat(new ObjectMapper().readTree(rubick.getFigures()))
          .isEqualTo(new ObjectMapper().readTree(RUBICK_FIGURES));
    } finally {
      runRepo.deleteAll();
    }
  }

  @Test
  @Commit
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void doomShardsAreJudged() throws IOException {
    try {
      MatchDomain match = seedMatch("9037038717");
      assertThat(runService.process(match)).isEqualTo(ReplayStatus.DONE);

      SkillEffectDomain doom = row(match, DOOM_SLOT, SHARDS);
      JsonNode figures = new ObjectMapper().readTree(doom.getFigures());

      System.out.println("SKILL EFFECTS 9037038717 doom: " + doom.getFigures());
      assertThat(doom.getCastCount()).isEqualTo(DOOM_CASTS);
      assertThat(figures).isEqualTo(new ObjectMapper().readTree(DOOM_FIGURES));
    } finally {
      runRepo.deleteAll();
    }
  }

  @Test
  @Commit
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void kineticFieldsAreJudgedAroundTheirUnit() throws IOException {
    try {
      MatchDomain match = seedMatch("9051430754");
      assertThat(runService.process(match)).isEqualTo(ReplayStatus.DONE);

      SkillEffectDomain row = row(match, FIELD_SLOT, FIELD);
      JsonNode figures = new ObjectMapper().readTree(row.getFigures());

      System.out.println("SKILL EFFECTS 9051430754 " + FIELD + ": " + row.getFigures());
      System.out.println("SKILL EFFECTS 9051430754 " + FIELD + " details: " + row.getDetails());
      assertThat(row.getCastCount()).isGreaterThanOrEqualTo(FIELD_MIN_CASTS);
      int judged =
          Stream.of("TRAP", "MISS", "NOT_COUNTED")
              .mapToInt(outcome -> figures.get(outcome).asInt())
              .sum();
      assertThat(judged).isEqualTo(row.getCastCount());
      long fromUnit =
          Stream.of(new ObjectMapper().readValue(row.getDetails(), JsonNode[].class))
              .filter(cast -> cast.get("numbers").path("centreFromUnit").asInt() == 1)
              .count();
      assertThat(fromUnit).isGreaterThanOrEqualTo(FIELD_MIN_CASTS);
    } finally {
      runRepo.deleteAll();
    }
  }

  @ParameterizedTest
  @CsvSource({
    "9058487700, 0, spear_of_mars, 42",
    "9044256648, 132, sacred_arrow, 86",
    "9040892342, 131, powershot, 69"
  })
  @Commit
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void lineSkillShotsAreJudged(String matchId, long slot, String entry, int minCasts)
      throws IOException {
    try {
      MatchDomain match = seedMatch(matchId);
      assertThat(runService.process(match)).isEqualTo(ReplayStatus.DONE);

      SkillEffectDomain row = row(match, slot, entry);
      JsonNode figures = new ObjectMapper().readTree(row.getFigures());

      System.out.println("SKILL EFFECTS " + matchId + " " + entry + ": " + row.getFigures());
      assertThat(row.getCastCount()).isGreaterThanOrEqualTo(minCasts);
      assertThat(figures.get("SEEN_HIT").asInt() + figures.get("DARK_HIT").asInt())
          .isGreaterThanOrEqualTo(1);
      int judged =
          Stream.of("SEEN_HIT", "DARK_HIT", "SEEN_MISS", "ALLY_SAVE", "NOT_COUNTED")
              .mapToInt(outcome -> figures.get(outcome).asInt())
              .sum();
      assertThat(judged).isEqualTo(row.getCastCount());
    } finally {
      runRepo.deleteAll();
    }
  }

  private SkillEffectDomain hookRow(MatchDomain match, long slot) {
    return row(match, slot, HOOK);
  }

  private SkillEffectDomain row(MatchDomain match, long slot, String entry) {
    return repo.findByMatchId(match.getId()).stream()
        .filter(r -> r.getPlayerSlot() == slot && entry.equals(r.getEntryKey()))
        .findFirst()
        .orElseThrow();
  }
}
