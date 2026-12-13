package com.ako.dbuff.service.ask;

import com.ako.dbuff.service.replay.analysis.skill.HookAspect;
import com.ako.dbuff.service.replay.analysis.skill.PromiseAspect;
import com.ako.dbuff.service.replay.analysis.skill.SkillCatalogEntry;
import com.ako.dbuff.service.replay.analysis.skill.SkillCatalogFile;
import com.ako.dbuff.service.replay.analysis.skill.TrapAspect;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import static org.assertj.core.api.Assertions.assertThat;

class AskSystemPromptTest {

  @Test
  void describesTheFiguresOfEverySkillEffectAspect() throws IOException {
    String prompt =
        new ClassPathResource("ask/system-prompt.md").getContentAsString(StandardCharsets.UTF_8);

    List<String> figureKeys =
        List.of(
            HookAspect.SEEN_HIT,
            HookAspect.DARK_HIT,
            HookAspect.SEEN_MISS,
            HookAspect.ALLY_SAVE,
            HookAspect.NOT_COUNTED,
            HookAspect.ACCURACY,
            TrapAspect.TRAP,
            TrapAspect.MISS,
            PromiseAspect.SAVE,
            PromiseAspect.IMPACT,
            PromiseAspect.MISSED);
    List<String> entryKeys =
        new SkillCatalogFile("replay/skills.yaml")
            .entries().stream().map(SkillCatalogEntry::key).toList();
    assertThat(prompt).contains("skill_effect");
    entryKeys.forEach(key -> assertThat(prompt).contains("`" + key + "`"));
    figureKeys.forEach(key -> assertThat(prompt).containsPattern("\\b" + key + "\\b"));
  }
}
