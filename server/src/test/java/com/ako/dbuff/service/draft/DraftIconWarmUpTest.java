package com.ako.dbuff.service.draft;

import com.ako.dbuff.service.draft.screen.AbilityIconLibrary;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class DraftIconWarmUpTest {

  private final AbilityIconLibrary icons = Mockito.mock(AbilityIconLibrary.class);
  private final DraftAdviceProperties properties = new DraftAdviceProperties();
  private final List<Runnable> started = new ArrayList<>();
  private final DraftIconWarmUp warmUp = new DraftIconWarmUp(properties, icons, started::add);

  @Test
  void afterStart_switchOff_loadsNothing() {
    warmUp.afterStart();

    assertThat(started).isEmpty();
    Mockito.verifyNoInteractions(icons);
  }

  @Test
  void afterStart_switchOn_loadsOffTheStartingThread() {
    properties.setEnabled(true);

    warmUp.afterStart();

    Mockito.verifyNoInteractions(icons);
    started.getFirst().run();
    Mockito.verify(icons).load();
  }

  @Test
  void loadInBackground_whileOneRuns_startsNoSecond() {
    warmUp.loadInBackground();
    warmUp.loadInBackground();

    assertThat(started).hasSize(1);
  }

  @Test
  void load_failing_isKeptThereAndTheNextOneStarts() {
    Mockito.doThrow(new IllegalStateException("no constants")).when(icons).load();
    warmUp.loadInBackground();

    assertThatCode(() -> started.getFirst().run()).doesNotThrowAnyException();
    warmUp.loadInBackground();

    assertThat(started).hasSize(2);
  }
}
