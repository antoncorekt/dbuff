package com.ako.dbuff.service.draft.screen;

import com.ako.dbuff.service.draft.DraftState.Cell;
import com.ako.dbuff.service.draft.DraftState.PoolCell;
import com.ako.dbuff.service.draft.DraftState.Recognised;
import com.ako.dbuff.service.draft.DraftState.Unrecognised;
import com.ako.dbuff.service.draft.screen.DraftScreenLayout.Box;
import com.ako.dbuff.service.draft.screen.IconMatcher.Match;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Reads the skill pool off the board. A cell is kept only when its icon is certain and fits the
 * build of a pool: the three regular skills of a group are one hero's, no two groups are of one
 * hero, and each of those heroes has at most one ultimate. Anything else is not recognised.
 */
public final class BoardReader {
  private static final int GROUP_SIZE = 3;

  private BoardReader() {}

  /** The 12 ultimates and then the 36 regular skills. {@code heroSkills} is by hero id. */
  public static List<PoolCell> read(
      BufferedImage screenshot,
      DraftScreenLayout layout,
      Map<Long, IconSignature> icons,
      Map<Long, Set<Long>> heroSkills) {
    return fit(
        matches(screenshot, layout.ultimates(), icons),
        matches(screenshot, layout.regulars(), icons),
        heroSkills);
  }

  static List<Optional<Match>> matches(
      BufferedImage screenshot, List<Box> cells, Map<Long, IconSignature> icons) {
    return cells.parallelStream().map(cell -> IconMatcher.best(screenshot, cell, icons)).toList();
  }

  /** Applies the build of a pool to the plain matches, both lists in cell order. */
  static List<PoolCell> fit(
      List<Optional<Match>> ultimates,
      List<Optional<Match>> regulars,
      Map<Long, Set<Long>> heroSkills) {
    Map<Long, Long> seen =
        Stream.concat(ultimates.stream(), regulars.stream())
            .map(BoardReader::certainSkill)
            .filter(Objects::nonNull)
            .collect(Collectors.groupingBy(id -> id, Collectors.counting()));
    List<Long> regularIds = onceOnly(regulars, seen);
    Long[] groupHeroes = groupHeroes(regularIds, heroSkills);
    List<PoolCell> pool = new ArrayList<>();
    pool.addAll(ultimateCells(onceOnly(ultimates, seen), groupHeroes, heroSkills));
    for (int i = 0; i < regularIds.size(); i++) {
      Long id = regularIds.get(i);
      Long hero = groupHeroes[i / GROUP_SIZE];
      boolean fits = id != null && hero != null && heroSkills.get(hero).contains(id);
      Cell cell = new Cell(false, i);
      pool.add(fits ? new Recognised(cell, id, hero) : new Unrecognised(cell));
    }
    return pool;
  }

  private static Long certainSkill(Optional<Match> match) {
    return match.filter(Match::isCertain).map(Match::skillId).orElse(null);
  }

  /** The certain skill of each cell, null where there is none or the skill is in two cells. */
  private static List<Long> onceOnly(List<Optional<Match>> matches, Map<Long, Long> seen) {
    return matches.stream()
        .map(BoardReader::certainSkill)
        .map(id -> id != null && seen.get(id) == 1 ? id : null)
        .toList();
  }

  /** The hero of each group of three, null where the cells do not agree on one. */
  private static Long[] groupHeroes(List<Long> ids, Map<Long, Set<Long>> heroSkills) {
    int groups = ids.size() / GROUP_SIZE;
    Long[] heroes = new Long[groups];
    long[] support = new long[groups];
    for (int group = 0; group < groups; group++) {
      Map<Long, Long> votes = new HashMap<>();
      for (Long id : ids.subList(group * GROUP_SIZE, (group + 1) * GROUP_SIZE)) {
        owners(id, heroSkills).forEach(hero -> votes.merge(hero, 1L, Long::sum));
      }
      long most = votes.values().stream().mapToLong(Long::longValue).max().orElse(0);
      List<Long> leaders = votes.keySet().stream().filter(hero -> votes.get(hero) == most).toList();
      if (leaders.size() == 1) {
        heroes[group] = leaders.getFirst();
        support[group] = most;
      }
    }
    return withoutRepeats(heroes, support);
  }

  /** A hero claimed by two groups stays with the better supported one, with none on a tie. */
  private static Long[] withoutRepeats(Long[] heroes, long[] support) {
    Long[] kept = heroes.clone();
    for (int group = 0; group < heroes.length; group++) {
      for (int other = 0; other < heroes.length; other++) {
        if (other != group
            && heroes[group] != null
            && heroes[group].equals(heroes[other])
            && support[other] >= support[group]) {
          kept[group] = null;
        }
      }
    }
    return kept;
  }

  private static List<PoolCell> ultimateCells(
      List<Long> ids, Long[] groupHeroes, Map<Long, Set<Long>> heroSkills) {
    Set<Long> onBoard = Stream.of(groupHeroes).filter(Objects::nonNull).collect(Collectors.toSet());
    boolean allHeroesKnown = onBoard.size() == groupHeroes.length;
    List<Long> heroes = new ArrayList<>();
    for (Long id : ids) {
      List<Long> owners = owners(id, heroSkills);
      List<Long> listed = owners.stream().filter(onBoard::contains).toList();
      // While a group is unread, its hero may be the owner of an ultimate.
      List<Long> possible = listed.isEmpty() && !allHeroesKnown ? owners : listed;
      heroes.add(possible.size() == 1 ? possible.getFirst() : null);
    }
    List<PoolCell> cells = new ArrayList<>();
    for (int i = 0; i < ids.size(); i++) {
      Long hero = heroes.get(i);
      boolean fits = hero != null && heroes.indexOf(hero) == heroes.lastIndexOf(hero);
      Cell cell = new Cell(true, i);
      cells.add(fits ? new Recognised(cell, ids.get(i), hero) : new Unrecognised(cell));
    }
    return cells;
  }

  private static List<Long> owners(Long skillId, Map<Long, Set<Long>> heroSkills) {
    return heroSkills.entrySet().stream()
        .filter(hero -> skillId != null && hero.getValue().contains(skillId))
        .map(Map.Entry::getKey)
        .toList();
  }
}
