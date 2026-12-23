package com.ako.dbuff.service.ask.tool;

import com.ako.dbuff.service.constant.ConstantNameResolver;
import com.ako.dbuff.service.constant.NameResolution;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Turns the hero and skill names of a tool input into ids; an unknown name carries a suggestion.
 */
@Component
@RequiredArgsConstructor
public class AskConstantNames {

  private final ConstantNameResolver names;
  private final AskToolArgs args;

  public long hero(JsonNode input, String field) {
    return single(input, field, names::resolveHeroes, names::suggestHero);
  }

  public long ability(JsonNode input, String field) {
    return single(input, field, names::resolveAbilities, names::suggestAbility);
  }

  public List<Long> abilities(JsonNode input, String field) {
    return ids(args.stringSet(input, field), names::resolveAbilities, names::suggestAbility);
  }

  private long single(
      JsonNode input,
      String field,
      Function<Set<String>, NameResolution> resolve,
      Function<String, Optional<String>> suggest) {
    Set<String> given = args.stringSet(input, field);
    if (given.size() != 1) {
      throw new AskToolException(field + " is required: exactly one name");
    }
    return ids(given, resolve, suggest).get(0);
  }

  private List<Long> ids(
      Set<String> given,
      Function<Set<String>, NameResolution> resolve,
      Function<String, Optional<String>> suggest) {
    NameResolution resolution = resolve.apply(given);
    if (resolution.hasUnresolved()) {
      List<String> messages = new ArrayList<>();
      for (String unknown : resolution.unresolvedNames()) {
        messages.add(
            suggest
                .apply(unknown)
                .map(s -> unknown + " (did you mean " + s + "?)")
                .orElse(unknown));
      }
      throw new AskToolException("Unknown name: " + String.join(", ", messages));
    }
    return new ArrayList<>(resolution.resolvedIds());
  }
}
