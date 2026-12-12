package com.ako.dbuff.service.replay;

import com.github.luben.zstd.ZstdOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CastSnapshotCodecTest {

  @Test
  void decode_returnsWhatWasEncoded() {
    List<CastSnapshot> snapshots =
        List.of(
            new CastSnapshot(
                "pudge_meat_hook",
                211.1,
                211.1,
                8,
                247,
                List.of(
                    new CastSnapshot.HeroPoint(0, -6700, 7100, true),
                    new CastSnapshot.HeroPoint(8, 120, -3400, false))),
            new CastSnapshot("tusk_ice_shards", 305.5, -2.0, 3, CastSnapshot.NO_FACING, List.of()));

    assertThat(CastSnapshotCodec.decode(CastSnapshotCodec.encode(snapshots))).isEqualTo(snapshots);
  }

  @Test
  void decode_returnsTheUnitsOfEveryFrame() {
    List<CastSnapshot> snapshots =
        List.of(
            new CastSnapshot(
                "disruptor_kinetic_field",
                40,
                40,
                2,
                90,
                List.of(new CastSnapshot.HeroPoint(2, 10, 20, true)),
                List.of(new CastSnapshot.UnitPoint(-6700, 7100))),
            new CastSnapshot("disruptor_kinetic_field", 40, 46, 2, 90, List.of(), List.of()));

    assertThat(CastSnapshotCodec.decode(CastSnapshotCodec.encode(snapshots))).isEqualTo(snapshots);
  }

  @Test
  void decode_readsAVersionOneBlobAsFramesWithoutUnits() throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (DataOutputStream out = new DataOutputStream(new ZstdOutputStream(bytes))) {
      out.writeInt(1);
      out.writeInt(1);
      out.writeUTF("pudge_meat_hook");
      out.writeInt(2);
      for (int second : new int[] {21_100, 21_120}) {
        out.writeByte(0);
        out.writeInt(21_100);
        out.writeInt(second);
        out.writeByte(8);
        out.writeShort(247);
        out.writeByte(1);
        out.writeByte(8);
        out.writeShort(120);
        out.writeShort(-3400);
        out.writeBoolean(true);
      }
    }

    List<CastSnapshot.HeroPoint> heroes = List.of(new CastSnapshot.HeroPoint(8, 120, -3400, true));
    assertThat(CastSnapshotCodec.decode(bytes.toByteArray()))
        .containsExactly(
            new CastSnapshot("pudge_meat_hook", 211, 211, 8, 247, heroes),
            new CastSnapshot("pudge_meat_hook", 211, 211.2, 8, 247, heroes));
  }

  @Test
  void encode_refusesAPositionThatDoesNotFitTheFormat() {
    List<CastSnapshot> bad =
        List.of(
            new CastSnapshot(
                "a", 1, 1, 0, 0, List.of(new CastSnapshot.HeroPoint(0, 40_000, 0, true))));

    assertThatThrownBy(() -> CastSnapshotCodec.encode(bad))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () ->
                CastSnapshotCodec.encode(
                    List.of(
                        new CastSnapshot(
                            "a",
                            1,
                            1,
                            0,
                            0,
                            List.of(),
                            List.of(new CastSnapshot.UnitPoint(0, -40_000))))))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
