package com.ako.dbuff.service.draft.screen;

import com.ako.dbuff.dao.model.PlayerDomain;
import com.ako.dbuff.service.discord.command.TextSimilarity;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.stream.Stream;

/** Says which of the names on the screen are players of the focus group. */
final class FocusPlayerMatcher {
  private static final int MAX_DISTANCE = 2;
  // A shorter name is too close to too many others to be matched with a misread letter.
  private static final int SHORTEST_FOR_DISTANCE = 5;

  private FocusPlayerMatcher() {}

  private record Candidate(long accountId, int distance) {}

  /**
   * The account of each read name, in the order given; a name that is empty, unknown or as close to
   * two accounts has none. An account is given to one name only: the closest, and to none when two
   * names are equally close. {@code focus} may hold several names of one account.
   */
  static List<OptionalLong> match(List<String> readNames, Collection<PlayerDomain> focus) {
    List<Candidate> closest = readNames.stream().map(name -> closest(name, focus)).toList();
    Map<Long, List<Integer>> claims = new HashMap<>();
    for (Candidate candidate : closest) {
      if (candidate != null) {
        claims
            .computeIfAbsent(candidate.accountId(), id -> new ArrayList<>())
            .add(candidate.distance());
      }
    }
    return closest.stream()
        .map(
            candidate ->
                candidate != null && wins(candidate.distance(), claims.get(candidate.accountId()))
                    ? OptionalLong.of(candidate.accountId())
                    : OptionalLong.empty())
        .toList();
  }

  private static boolean wins(int distance, List<Integer> claims) {
    return claims.stream().allMatch(other -> other >= distance)
        && claims.stream().filter(other -> other == distance).count() == 1;
  }

  /** The one account nearest to the name, null when there is none or more than one. */
  private static Candidate closest(String readName, Collection<PlayerDomain> focus) {
    if (readName == null) {
      return null;
    }
    String read = normalised(readName);
    List<Candidate> near =
        focus.stream()
            .filter(player -> player.getId() != null && player.getName() != null)
            .flatMap(
                player -> {
                  // A stored name can carry a tag too, which the name off the screen has lost.
                  String known =
                      normalised(PlayerNameReader.clean(player.getName()).orElse(player.getName()));
                  int distance = TextSimilarity.editDistance(read, known);
                  boolean close =
                      distance == 0
                          || distance <= MAX_DISTANCE
                              && Math.min(read.length(), known.length()) >= SHORTEST_FOR_DISTANCE;
                  return close
                      ? Stream.of(new Candidate(player.getId(), distance))
                      : Stream.empty();
                })
            .toList();
    int best = near.stream().mapToInt(Candidate::distance).min().orElse(0);
    List<Long> accounts =
        near.stream()
            .filter(candidate -> candidate.distance() == best)
            .map(Candidate::accountId)
            .distinct()
            .toList();
    return accounts.size() == 1 ? new Candidate(accounts.getFirst(), best) : null;
  }

  private static String normalised(String name) {
    return name.strip().toLowerCase(Locale.ROOT);
  }
}
