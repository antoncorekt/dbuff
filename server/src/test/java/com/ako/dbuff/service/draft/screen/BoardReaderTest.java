package com.ako.dbuff.service.draft.screen;

import com.ako.dbuff.service.draft.DraftState.Cell;
import com.ako.dbuff.service.draft.DraftState.PoolCell;
import com.ako.dbuff.service.draft.DraftState.Recognised;
import com.ako.dbuff.service.draft.DraftState.Unrecognised;
import com.ako.dbuff.service.draft.screen.IconMatcher.Match;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Hero h has the regular skills h*10+1..3 and the ultimate h*10+4. */
class BoardReaderTest {
  private static final Set<Long> ULTIMATES = Set.of(14L, 15L, 24L, 34L);

  private final Map<Long, Set<Long>> heroSkills =
      Map.of(1L, skills(1), 2L, skills(2), 3L, skills(3));

  @Test
  void gives_a_group_and_its_ultimate_to_one_hero() {
    List<PoolCell> pool = fit(List.of(certain(14)), certain(11), certain(12), certain(13));

    assertThat(pool)
        .containsExactly(
            new Recognised(new Cell(true, 0), 14, 1),
            new Recognised(new Cell(false, 0), 11, 1),
            new Recognised(new Cell(false, 1), 12, 1),
            new Recognised(new Cell(false, 2), 13, 1));
  }

  @Test
  void does_not_recognise_a_cell_of_a_hero_whose_ultimate_is_on_the_board() {
    List<PoolCell> pool = fit(List.of(certain(24)), certain(11), certain(22), certain(13));

    assertThat(pool.get(2)).isEqualTo(new Unrecognised(new Cell(false, 1)));
    assertThat(pool.get(1)).isInstanceOf(Recognised.class);
    assertThat(pool.get(3)).isInstanceOf(Recognised.class);
  }

  @Test
  void does_not_recognise_a_cell_of_the_hero_of_another_group() {
    List<PoolCell> pool =
        fit(
            List.of(),
            certain(11),
            certain(22),
            certain(13),
            certain(21),
            certain(23),
            Optional.empty());

    assertThat(pool.get(1)).isEqualTo(new Unrecognised(new Cell(false, 1)));
  }

  @Test
  void keeps_a_filler_with_its_own_hero() {
    List<PoolCell> pool = fit(List.of(certain(14)), certain(11), certain(22), certain(13));

    assertThat(pool.get(2)).isEqualTo(new Recognised(new Cell(false, 1), 22, 2));
  }

  @Test
  void does_not_keep_a_filler_while_a_hero_of_the_board_is_unknown() {
    List<PoolCell> pool =
        fit(
            List.of(certain(14), Optional.empty()),
            certain(11),
            certain(32),
            certain(13),
            Optional.empty(),
            Optional.empty(),
            Optional.empty());

    assertThat(pool.get(3)).isEqualTo(new Unrecognised(new Cell(false, 1)));
  }

  @Test
  void does_not_recognise_a_group_of_three_heroes() {
    List<PoolCell> pool = fit(List.of(), certain(11), certain(22), certain(33));

    assertThat(pool).allMatch(Unrecognised.class::isInstance);
  }

  @Test
  void does_not_name_a_group_by_one_cell() {
    List<PoolCell> pool = fit(List.of(), certain(11), Optional.empty(), Optional.empty());

    assertThat(pool).allMatch(Unrecognised.class::isInstance);
  }

  @Test
  void does_not_take_an_uncertain_match() {
    Optional<Match> weak = Optional.of(new Match(12, IconMatcher.MIN_SCORE - 0.01, 0.5));
    Optional<Match> close = Optional.of(new Match(13, 0.9, IconMatcher.MIN_GAP - 0.001));

    List<PoolCell> pool = fit(List.of(certain(14)), certain(11), weak, close);

    assertThat(pool)
        .extracting(cell -> cell instanceof Recognised)
        .containsExactly(true, false, false, false);
  }

  @Test
  void does_not_recognise_two_ultimates_of_one_hero() {
    Map<Long, Set<Long>> kits = Map.of(1L, Set.of(11L, 12L, 13L, 14L, 15L), 2L, skills(2));

    List<PoolCell> pool =
        BoardReader.fit(
            List.of(certain(14), certain(15), certain(24)),
            List.of(certain(11), certain(12), certain(13), certain(21), certain(22), certain(23)),
            kits,
            ULTIMATES);

    assertThat(pool.get(0)).isEqualTo(new Unrecognised(new Cell(true, 0)));
    assertThat(pool.get(1)).isEqualTo(new Unrecognised(new Cell(true, 1)));
    assertThat(pool.get(2)).isEqualTo(new Recognised(new Cell(true, 2), 24, 2));
  }

  @Test
  void does_not_recognise_an_ultimate_of_a_hero_that_is_not_on_the_board() {
    List<PoolCell> pool = fit(List.of(certain(24)), certain(11), certain(12), certain(13));

    assertThat(pool.getFirst()).isEqualTo(new Unrecognised(new Cell(true, 0)));
  }

  @Test
  void keeps_the_ultimate_of_a_hero_whose_group_was_not_read() {
    List<PoolCell> pool =
        fit(List.of(certain(24)), Optional.empty(), Optional.empty(), Optional.empty());

    assertThat(pool.getFirst()).isEqualTo(new Recognised(new Cell(true, 0), 24, 2));
  }

  @Test
  void does_not_recognise_a_skill_seen_in_two_cells() {
    List<PoolCell> pool = fit(List.of(), certain(11), certain(11), certain(13));

    assertThat(pool)
        .extracting(cell -> cell instanceof Recognised)
        .containsExactly(false, false, false);
  }

  @Test
  void gives_a_hero_claimed_by_two_groups_to_the_better_supported_one() {
    List<PoolCell> pool =
        fit(
            List.of(),
            certain(11),
            certain(12),
            Optional.empty(),
            certain(13),
            Optional.empty(),
            Optional.empty());

    assertThat(pool)
        .extracting(cell -> cell instanceof Recognised)
        .containsExactly(true, true, false, false, false, false);
  }

  @Test
  void gives_a_hero_claimed_equally_by_two_groups_to_neither() {
    Map<Long, Set<Long>> kits = Map.of(1L, Set.of(11L, 12L, 13L, 16L));

    List<PoolCell> pool =
        BoardReader.fit(
            List.of(),
            List.of(
                certain(11),
                certain(12),
                Optional.empty(),
                certain(13),
                certain(16),
                Optional.empty()),
            kits,
            ULTIMATES);

    assertThat(pool).allMatch(Unrecognised.class::isInstance);
  }

  @Test
  void does_not_keep_a_filler_that_two_heroes_share() {
    Map<Long, Set<Long>> kits = Map.of(1L, skills(1), 2L, Set.of(22L), 3L, Set.of(22L));

    List<PoolCell> pool =
        BoardReader.fit(
            List.of(certain(14)), List.of(certain(11), certain(22), certain(13)), kits, ULTIMATES);

    assertThat(pool.get(2)).isEqualTo(new Unrecognised(new Cell(false, 1)));
  }

  @Test
  void keeps_a_filler_when_the_ultimates_name_every_hero_of_an_unread_group() {
    List<PoolCell> pool =
        fit(
            List.of(certain(14), certain(34)),
            certain(11),
            certain(22),
            certain(13),
            Optional.empty(),
            Optional.empty(),
            Optional.empty());

    assertThat(pool.get(3)).isEqualTo(new Recognised(new Cell(false, 1), 22, 2));
  }

  @Test
  void does_not_keep_a_filler_when_two_ultimates_name_one_hero() {
    Map<Long, Set<Long>> kits = Map.of(1L, Set.of(11L, 12L, 13L, 14L, 15L), 2L, skills(2));

    List<PoolCell> pool =
        BoardReader.fit(
            List.of(certain(14), certain(15)),
            List.of(
                certain(11),
                certain(22),
                certain(13),
                Optional.empty(),
                Optional.empty(),
                Optional.empty()),
            kits,
            ULTIMATES);

    assertThat(pool.get(3)).isEqualTo(new Unrecognised(new Cell(false, 1)));
  }

  @Test
  void does_not_recognise_more_ultimates_without_a_group_than_there_are_unread_groups() {
    List<PoolCell> pool =
        fit(
            List.of(certain(24), certain(34)),
            certain(11),
            certain(12),
            certain(13),
            Optional.empty(),
            Optional.empty(),
            Optional.empty());

    assertThat(pool.subList(0, 2)).allMatch(Unrecognised.class::isInstance);
  }

  @Test
  void does_not_recognise_a_regular_skill_in_an_ultimate_cell() {
    List<PoolCell> pool = fit(List.of(certain(11)), Optional.empty(), certain(12), certain(13));

    assertThat(pool.get(0)).isEqualTo(new Unrecognised(new Cell(true, 0)));
    assertThat(pool.get(2)).isInstanceOf(Recognised.class);
  }

  @Test
  void does_not_recognise_an_ultimate_in_a_regular_cell_nor_count_it_for_its_hero() {
    List<PoolCell> pool = fit(List.of(), certain(11), certain(14), Optional.empty());

    assertThat(pool).allMatch(Unrecognised.class::isInstance);
  }

  @SafeVarargs
  private List<PoolCell> fit(List<Optional<Match>> ultimates, Optional<Match>... regulars) {
    return BoardReader.fit(ultimates, new ArrayList<>(List.of(regulars)), heroSkills, ULTIMATES);
  }

  private static Optional<Match> certain(long skillId) {
    return Optional.of(new Match(skillId, 0.9, 0.3));
  }

  private static Set<Long> skills(long hero) {
    return Set.copyOf(LongStream.rangeClosed(hero * 10 + 1, hero * 10 + 4).boxed().toList());
  }
}
