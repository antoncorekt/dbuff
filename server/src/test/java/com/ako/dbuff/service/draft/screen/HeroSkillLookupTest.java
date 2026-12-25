package com.ako.dbuff.service.draft.screen;

import com.ako.dbuff.service.constant.ConstantsManagers;
import com.ako.dbuff.service.constant.data.AbilityConstant;
import com.ako.dbuff.service.constant.data.HeroConstant;
import com.ako.dbuff.service.constant.data.HeroesAbilityConstant;
import com.ako.dbuff.service.discord.command.SkillNameIndex;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class HeroSkillLookupTest {
  private final ConstantsManagers constants = mock(ConstantsManagers.class);
  private final SkillNameIndex names = mock(SkillNameIndex.class);

  private static HeroesAbilityConstant kit(String... abilities) {
    return new HeroesAbilityConstant(List.of(abilities));
  }

  @Test
  void the_sixth_ability_of_a_hero_is_the_ultimate() {
    assertThat(
            HeroSkillLookup.ultimateNames(
                List.of(kit("a", "b", "c", "hidden", "hidden", "ult", "later"), kit("x", "y"))))
        .containsExactlyInAnyOrder("ult", "ogre_magi_multicast");
  }

  @Test
  void a_hero_without_a_list_or_with_a_short_one_has_none() {
    assertThat(
            HeroSkillLookup.ultimateNames(
                List.of(new HeroesAbilityConstant(), kit("a", "b", "c", "d", "e"))))
        .containsExactly("ogre_magi_multicast");
  }

  @Test
  void reads_the_skills_and_ultimates_of_every_hero() {
    when(constants.getHeroConstantMap())
        .thenReturn(
            Map.of(
                "1", new HeroConstant("1", "npc_one", "One"),
                "2", new HeroConstant("2", "npc_ogre", "Ogre")));
    // An unknown ability before the ultimate must not move the place of the ultimate.
    when(constants.getHeroAbilitiesMap())
        .thenReturn(
            Map.of(
                "npc_one", kit("q", "unknown", "e", "d", "f", "r"),
                "npc_ogre",
                    kit("fire", "ignite", "lust", "d", "f", "luck", "ogre_magi_multicast")));
    when(names.skillsOfHero(1)).thenReturn(List.of(11L, 13L, 14L));
    when(names.skillsOfHero(2)).thenReturn(List.of(21L, 27L));
    when(names.internalName(11)).thenReturn(Optional.of("q"));
    when(names.internalName(13)).thenReturn(Optional.of("e"));
    when(names.internalName(14)).thenReturn(Optional.of("r"));
    when(names.internalName(21)).thenReturn(Optional.of("fire"));
    when(names.internalName(27)).thenReturn(Optional.of("ogre_magi_multicast"));

    HeroSkillLookup.HeroSkills skills = new HeroSkillLookup(constants, names).read();

    assertThat(skills.byHero())
        .containsExactlyInAnyOrderEntriesOf(
            Map.of(1L, Set.of(11L, 13L, 14L), 2L, Set.of(21L, 27L)));
    assertThat(skills.ultimates()).containsExactlyInAnyOrder(14L, 27L);
    assertThat(skills.all()).containsExactlyInAnyOrder(11L, 13L, 14L, 21L, 27L);
  }

  private static AbilityConstant ability(Boolean innate, String... behavior) {
    return AbilityConstant.builder().is_innate(innate).behavior(List.of(behavior)).build();
  }

  @Test
  void leaves_out_innates_and_hidden_abilities() {
    hero("q", "passive_innate", "stub", "plain", "unknown_to_constants");
    when(constants.getAllAbilityConstants())
        .thenReturn(
            Map.of(
                "q", ability(false, "Passive"),
                "passive_innate", ability(true, "Passive"),
                "stub", ability(null, "Passive", "Hidden"),
                "plain", AbilityConstant.builder().build()));

    assertThat(new HeroSkillLookup(constants, names).read().all())
        .containsExactlyInAnyOrder(1L, 4L, 5L);
  }

  @Test
  void takes_the_draft_variant_of_a_skill_instead_of_the_listed_one() {
    hero("strike", "a", "b", "c", "d", "blast");
    when(names.displayToInternal())
        .thenReturn(Map.of("Strike", "strike_ad", "Blast", "blast_ad", "A", "a"));
    when(names.resolve("strike_ad")).thenReturn(List.of(101L));
    when(names.resolve("blast_ad")).thenReturn(List.of(106L));

    HeroSkillLookup.HeroSkills skills = new HeroSkillLookup(constants, names).read();

    assertThat(skills.all()).containsExactlyInAnyOrder(101L, 2L, 3L, 4L, 5L, 106L);
    assertThat(skills.ultimates()).containsExactly(106L);
  }

  /** One hero whose list is these names; the skill at place i has the id i + 1. */
  private void hero(String... abilities) {
    when(constants.getHeroConstantMap())
        .thenReturn(Map.of("1", new HeroConstant("1", "npc_one", "One")));
    when(constants.getHeroAbilitiesMap()).thenReturn(Map.of("npc_one", kit(abilities)));
    for (int i = 0; i < abilities.length; i++) {
      when(names.internalName(i + 1)).thenReturn(Optional.of(abilities[i]));
    }
    when(names.skillsOfHero(1))
        .thenReturn(LongStream.rangeClosed(1, abilities.length).boxed().toList());
  }
}
