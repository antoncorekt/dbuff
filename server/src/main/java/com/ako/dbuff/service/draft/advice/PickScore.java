package com.ako.dbuff.service.draft.advice;

import com.ako.dbuff.service.draft.advice.DraftAdvice.Pick;
import com.ako.dbuff.service.draft.advice.DraftFigures.HeroSkill;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillCounts;
import com.ako.dbuff.service.replay.analysis.skillstat.SkillPair;
import com.ako.dbuff.service.windrun.GlobalSkillStat;
import java.util.Map;

/**
 * What a pick is worth, in win rate: how far it is above one half, plus how much it wins together
 * with what is already held.
 */
public final class PickScore {
  private static final double EVEN = 0.5;

  /** See {@code DraftAdviceProperties}. */
  public record Priors(int playerGames, int pairGames) {}

  private final DraftFigures figures;
  private final Priors priors;

  public PickScore(DraftFigures figures, Priors priors) {
    this.figures = figures;
    this.priors = priors;
  }

  /** Wins over games in the dump; one half for what the dump does not have. */
  public double globalRate(Pick pick) {
    GlobalSkillStat stat =
        switch (pick) {
          case Pick.Skill skill -> figures.skills().get(skill.skillId());
          case Pick.Hero hero -> figures.heroes().get(hero.heroId());
        };
    return stat == null || stat.games() == 0 ? EVEN : (double) stat.wins() / stat.games();
  }

  /** The global rate moved by the player's own games. A hero has no personal part. */
  public double personalRate(long accountId, Pick pick) {
    double global = globalRate(pick);
    return switch (pick) {
      case Pick.Skill skill -> {
        SkillCounts own =
            figures
                .playerSkills()
                .getOrDefault(accountId, Map.of())
                .getOrDefault(skill.skillId(), SkillCounts.NONE);
        yield own.games() == 0
            ? global
            : (own.wins() + priors.playerGames() * global) / (own.games() + priors.playerGames());
      }
      case Pick.Hero hero -> global;
    };
  }

  /** What the pick is worth to the player by itself. */
  public double strength(long accountId, Pick pick) {
    return personalRate(accountId, pick) - EVEN;
  }

  /**
   * How far the two together are above what each brings alone, shrunk towards 0 for a pair seen in
   * few games; 0 for a pair the dump does not have and for two heroes.
   */
  public double lift(Pick first, Pick second) {
    GlobalSkillStat together =
        switch (first) {
          case Pick.Skill a ->
              switch (second) {
                case Pick.Skill b -> figures.pairs().get(SkillPair.of(a.skillId(), b.skillId()));
                case Pick.Hero b -> withHero(b.heroId(), a.skillId());
              };
          case Pick.Hero a ->
              switch (second) {
                case Pick.Skill b -> withHero(a.heroId(), b.skillId());
                case Pick.Hero b -> null;
              };
        };
    if (together == null || together.games() == 0) {
      return 0;
    }
    double expected = globalRate(first) + globalRate(second) - EVEN;
    double seen = (double) together.games() / (together.games() + priors.pairGames());
    return ((double) together.wins() / together.games() - expected) * seen;
  }

  private GlobalSkillStat withHero(long heroId, long skillId) {
    return figures.heroSkills().get(new HeroSkill(heroId, skillId));
  }
}
