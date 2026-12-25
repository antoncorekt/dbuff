package com.ako.dbuff.service.draft;

import com.ako.dbuff.service.draft.screen.AbilityIconLibrary;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Loads the skill icons off the thread that asks for them: after the start and when missing. */
@Slf4j
@Component
public class DraftIconWarmUp {
  private final DraftAdviceProperties properties;
  private final AbilityIconLibrary icons;
  private final Executor executor;
  private final AtomicBoolean loading = new AtomicBoolean();

  @Autowired
  public DraftIconWarmUp(DraftAdviceProperties properties, AbilityIconLibrary icons) {
    // A platform thread: a load holds its thread for up to the library's limit, in a monitor.
    this(
        properties,
        icons,
        task -> Thread.ofPlatform().daemon().name("draft-icon-load").start(task));
  }

  DraftIconWarmUp(DraftAdviceProperties properties, AbilityIconLibrary icons, Executor executor) {
    this.properties = properties;
    this.icons = icons;
    this.executor = executor;
  }

  @EventListener(ApplicationReadyEvent.class)
  public void afterStart() {
    if (properties.isEnabled()) {
      loadInBackground();
    }
  }

  /** Does nothing while a load is running. */
  void loadInBackground() {
    if (loading.compareAndSet(false, true)) {
      executor.execute(this::load);
    }
  }

  private void load() {
    try {
      icons.load();
    } catch (RuntimeException e) {
      log.error("Loading the skill icons failed; the next draft screenshot starts it again", e);
    } finally {
      loading.set(false);
    }
  }
}
