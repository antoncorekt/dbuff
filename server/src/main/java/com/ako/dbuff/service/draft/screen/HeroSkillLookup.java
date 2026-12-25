package com.ako.dbuff.service.draft.screen;

import com.ako.dbuff.service.constant.ConstantsManagers;
import com.ako.dbuff.service.constant.data.AbilityConstant;
import com.ako.dbuff.service.constant.data.HeroConstant;
import com.ako.dbuff.service.constant.data.HeroesAbilityConstant;
import com.ako.dbuff.service.discord.command.SkillNameIndex;
import com.ako.dbuff.service.replay.analysis.role.SkillFunctions;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Which skills each hero can bring to an Ability Draft board and which of them are ultimates, from
 * the constants. Innates and hidden abilities are never on a board, and many have no icon.
 */
@Component
@RequiredArgsConstructor
public class HeroSkillLookup {
  // The constants have no ultimate flag: it is the sixth ability of a hero's list.
  private static final int ULTIMATE_POSITION = 5;
  // Ogre Magi's list is one longer before it.
  private static final String ULTIMATE_ELSEWHERE = "ogre_magi_multicast";
  // Invoker's and Kez's lists name the skills of a normal game; a draft has these variants.

  private final ConstantsManagers constants;
  private final SkillNameIndex skillNames;

  /** {@code byHero} is by hero id and holds regular skills and ultimates. */
  public record HeroSkills(Map<Long, Set<Long>> byHero, Set<Long> ultimates) {
    public Set<Long> all() {
      return byHero.values().stream().flatMap(Set::stream).collect(Collectors.toSet());
    }
  }

  public HeroSkills read() {
    Set<String> ultimateNames = ultimateNames(constants.getHeroAbilitiesMap().values());
    Map<String, AbilityConstant> abilities = constants.getAllAbilityConstants();
    Set<String> allNames = Set.copyOf(skillNames.displayToInternal().values());
    Map<Long, Set<Long>> byHero = new HashMap<>();
    Set<Long> ultimates = new HashSet<>();
    constants.getHeroConstantMap().values().stream()
        .map(HeroConstant::getId)
        .filter(Objects::nonNull)
        .map(Long::valueOf)
        .forEach(
            hero -> {
              Set<Long> skills = new HashSet<>();
              for (long listed : skillNames.skillsOfHero(hero)) {
                String name = skillNames.internalName(listed).orElseThrow();
                String drafted =
                    allNames.contains(name + SkillFunctions.AD_SUFFIX)
                        ? name + SkillFunctions.AD_SUFFIX
                        : name;
                if (isOnBoards(abilities.get(drafted))) {
                  long id = drafted.equals(name) ? listed : skillNames.resolve(drafted).getFirst();
                  skills.add(id);
                  if (ultimateNames.contains(name)) {
                    ultimates.add(id);
                  }
                }
              }
              byHero.put(hero, Set.copyOf(skills));
            });
    return new HeroSkills(Map.copyOf(byHero), Set.copyOf(ultimates));
  }

  /** An ability the constants do not describe is kept: a new one may be missing there. */
  private static boolean isOnBoards(AbilityConstant ability) {
    return ability == null
        || !Boolean.TRUE.equals(ability.getIs_innate())
            && (ability.getBehavior() == null
                || !ability.getBehavior().contains(SkillFunctions.HIDDEN));
  }

  /** The internal names of the ultimates. The lists must be as stored, unknown names included. */
  static Set<String> ultimateNames(Collection<HeroesAbilityConstant> kits) {
    Set<String> names =
        kits.stream()
            .map(HeroesAbilityConstant::getAbilities)
            .filter(abilities -> abilities != null && abilities.size() > ULTIMATE_POSITION)
            .map(abilities -> abilities.get(ULTIMATE_POSITION))
            .collect(Collectors.toCollection(HashSet::new));
    names.add(ULTIMATE_ELSEWHERE);
    return names;
  }
}
