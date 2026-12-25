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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.LongPredicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Reads the skill pool off the board. A cell is kept only when its icon is certain and fits the
 * build of a pool: a group of three regular skills is the hero of at least two of them, no two
 * groups are of one hero, and each of those heroes has at most one ultimate. The third cell of a
 * group may be a filler, a skill of a hero that has no ultimate on the board. An ultimate is only
 * believed in an ultimate cell and a regular skill in a regular one. Anything else is not
 * recognised.
 */
public final class BoardReader {
  private static final int GROUP_SIZE = 3;
  private static final int CELLS_THAT_NAME_A_HERO = 2;

  private BoardReader() {}

  /**
   * The 12 ultimates and then the 36 regular skills. {@code heroSkills} is by hero id and holds
   * both kinds; {@code ultimateSkills} says which of them are ultimates.
   */
  public static List<PoolCell> read(
      BufferedImage screenshot,
      DraftScreenLayout layout,
      Map<Long, IconSignature> icons,
      Map<Long, Set<Long>> heroSkills,
      Set<Long> ultimateSkills) {
    return fit(
        matches(screenshot, layout.ultimates(), icons),
        matches(screenshot, layout.regulars(), icons),
        heroSkills,
        ultimateSkills);
  }

  static List<Optional<Match>> matches(
      BufferedImage screenshot, List<Box> cells, Map<Long, IconSignature> icons) {
    return cells.parallelStream().map(cell -> IconMatcher.best(screenshot, cell, icons)).toList();
  }

  /** Applies the build of a pool to the plain matches, both lists in cell order. */
  static List<PoolCell> fit(
      List<Optional<Match>> ultimateMatches,
      List<Optional<Match>> regularMatches,
      Map<Long, Set<Long>> heroSkills,
      Set<Long> ultimateSkills) {
    // A match of the other kind is a misread: it neither fills its cell nor counts for a hero.
    List<Optional<Match>> ultimates = only(ultimateMatches, ultimateSkills::contains);
    List<Optional<Match>> regulars = only(regularMatches, id -> !ultimateSkills.contains(id));
    Map<Long, Long> seen =
        Stream.concat(ultimates.stream(), regulars.stream())
            .map(BoardReader::certainSkill)
            .filter(Objects::nonNull)
            .collect(Collectors.groupingBy(id -> id, Collectors.counting()));
    List<Long> regularIds = onceOnly(regulars, seen);
    Long[] groupHeroes = groupHeroes(regularIds, heroSkills);
    List<Long> ultimateIds = onceOnly(ultimates, seen);
    Set<Long> onBoard = Stream.of(groupHeroes).filter(Objects::nonNull).collect(Collectors.toSet());
    int unreadGroups = groupHeroes.length - onBoard.size();
    // A filler can be told from a misread only when every hero of the board is known.
    boolean allHeroesKnown =
        unreadGroups == 0 || distinctOwners(ultimateIds, heroSkills) == groupHeroes.length;
    List<PoolCell> pool = new ArrayList<>();
    pool.addAll(ultimateCells(ultimateIds, onBoard, unreadGroups, heroSkills));
    Set<Long> boardHeroes = new HashSet<>(onBoard);
    ultimates.forEach(match -> boardHeroes.addAll(owners(certainSkill(match), heroSkills)));
    for (int i = 0; i < regularIds.size(); i++) {
      Long id = regularIds.get(i);
      Long groupHero = groupHeroes[i / GROUP_SIZE];
      List<Long> owners = owners(id, heroSkills);
      Long owner = null;
      if (groupHero != null && owners.contains(groupHero)) {
        owner = groupHero;
      } else if (groupHero != null
          && allHeroesKnown
          && owners.size() == 1
          && !boardHeroes.contains(owners.getFirst())) {
        owner = owners.getFirst();
      }
      Cell cell = new Cell(false, i);
      pool.add(owner != null ? new Recognised(cell, id, owner) : new Unrecognised(cell));
    }
    return pool;
  }

  private static List<Optional<Match>> only(List<Optional<Match>> matches, LongPredicate kind) {
    return matches.stream()
        .map(match -> match.filter(found -> kind.test(found.skillId())))
        .toList();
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

  /** The hero of each group of three, null where no two cells agree on one. */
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
      if (most >= CELLS_THAT_NAME_A_HERO && leaders.size() == 1) {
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

  /** How many heroes the skills name, counting only skills that belong to one hero. */
  private static long distinctOwners(List<Long> ids, Map<Long, Set<Long>> heroSkills) {
    return ids.stream()
        .map(id -> owners(id, heroSkills))
        .filter(owners -> owners.size() == 1)
        .distinct()
        .count();
  }

  private static List<PoolCell> ultimateCells(
      List<Long> ids, Set<Long> onBoard, int unreadGroups, Map<Long, Set<Long>> heroSkills) {
    List<Long> heroes = new ArrayList<>();
    for (Long id : ids) {
      List<Long> owners = owners(id, heroSkills);
      List<Long> listed = owners.stream().filter(onBoard::contains).toList();
      // While a group is unread, its hero may be the owner of an ultimate.
      List<Long> possible = listed.isEmpty() && unreadGroups > 0 ? owners : listed;
      heroes.add(possible.size() == 1 ? possible.getFirst() : null);
    }
    // More heroes without a group than unread groups: some of them are misreads.
    long strays =
        heroes.stream().filter(hero -> hero != null && !onBoard.contains(hero)).distinct().count();
    List<PoolCell> cells = new ArrayList<>();
    for (int i = 0; i < ids.size(); i++) {
      Long hero = heroes.get(i);
      boolean fits =
          hero != null
              && heroes.indexOf(hero) == heroes.lastIndexOf(hero)
              && (onBoard.contains(hero) || strays <= unreadGroups);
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
