package com.ako.dbuff.service.draft.screen;

import com.ako.dbuff.service.discord.command.SkillNameIndex;
import com.ako.dbuff.service.replay.report.chart.SkillIconImages;
import java.awt.image.BufferedImage;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class AbilityIconLibraryTest {
  private final HeroSkillLookup lookup = mock(HeroSkillLookup.class);
  private final SkillNameIndex names = mock(SkillNameIndex.class);
  private final SkillIconImages icons = mock(SkillIconImages.class);
  private final AbilityIconLibrary library = new AbilityIconLibrary(lookup, names, icons);

  private void skills(int count) {
    Set<Long> ids = LongStream.rangeClosed(1, count).boxed().collect(Collectors.toSet());
    when(lookup.read()).thenReturn(new HeroSkillLookup.HeroSkills(Map.of(1L, ids), Set.of()));
  }

  @BeforeEach
  void names() {
    when(names.internalName(anyLong()))
        .thenAnswer(call -> Optional.of("skill_" + call.getArgument(0)));
    doAnswer(call -> iconOf(call.getArgument(0))).when(icons).ability(anyString());
  }

  private static Optional<byte[]> iconOf(String name) {
    long id = Long.parseLong(name.substring("skill_".length()));
    return Optional.of(DrawnIcons.png(DrawnIcons.icon(id)));
  }

  @Test
  void is_not_ready_before_loading() {
    assertThat(library.ready()).isFalse();
    assertThat(library.signatures()).isEmpty();
  }

  @Test
  void is_not_ready_without_skills() {
    skills(0);

    library.load();

    assertThat(library.ready()).isFalse();
  }

  @Test
  void loads_a_signature_of_every_skill() {
    skills(3);

    library.load();

    assertThat(library.signatures()).containsOnlyKeys(1L, 2L, 3L);
    assertThat(library.ready()).isTrue();
  }

  @Test
  void forgets_a_skill_that_is_no_longer_listed() {
    skills(3);
    library.load();
    skills(2);

    library.load();

    assertThat(library.signatures()).containsOnlyKeys(1L, 2L);
  }

  @Test
  void is_ready_with_95_percent_of_the_skills() {
    skills(20);
    doReturn(Optional.empty()).when(icons).ability("skill_7");

    library.load();

    assertThat(library.ready()).isTrue();
  }

  @Test
  void is_not_ready_with_less_than_95_percent() {
    skills(20);
    doReturn(Optional.empty()).when(icons).ability("skill_7");
    doReturn(Optional.empty()).when(icons).ability("skill_8");

    library.load();

    assertThat(library.ready()).isFalse();
  }

  @Test
  void asks_again_only_for_the_icons_that_failed() {
    skills(3);
    doReturn(Optional.empty()).when(icons).ability("skill_2");
    library.load();
    assertThat(library.signatures()).containsOnlyKeys(1L, 3L);
    clearInvocations(icons);
    doReturn(iconOf("skill_2")).when(icons).ability("skill_2");

    library.load();

    verify(icons).ability("skill_2");
    verifyNoMoreInteractions(icons);
    assertThat(library.signatures()).containsOnlyKeys(1L, 2L, 3L);
  }

  @Test
  void leaves_out_a_flat_icon() {
    skills(2);
    BufferedImage flat = new BufferedImage(32, 32, BufferedImage.TYPE_INT_RGB);
    doReturn(Optional.of(DrawnIcons.png(flat))).when(icons).ability("skill_2");

    library.load();

    assertThat(library.signatures()).containsOnlyKeys(1L);
  }

  @Test
  void runs_eight_downloads_at_once() {
    skills(16);
    AtomicInteger running = new AtomicInteger();
    AtomicInteger most = new AtomicInteger();
    CyclicBarrier eight = new CyclicBarrier(8);
    doAnswer(
            call -> {
              most.accumulateAndGet(running.incrementAndGet(), Math::max);
              try {
                eight.await(5, TimeUnit.SECONDS);
              } catch (BrokenBarrierException | TimeoutException e) {
                return Optional.empty();
              } finally {
                running.decrementAndGet();
              }
              return iconOf(call.getArgument(0));
            })
        .when(icons)
        .ability(anyString());

    library.load();

    assertThat(most.get()).isEqualTo(8);
    assertThat(library.signatures()).hasSize(16);
  }

  @Test
  void ends_at_the_time_limit_and_stops_the_downloads() throws InterruptedException {
    AbilityIconLibrary limited =
        new AbilityIconLibrary(lookup, names, icons, Duration.ofMillis(500));
    skills(2);
    CountDownLatch interrupted = new CountDownLatch(1);
    doAnswer(
            call -> {
              try {
                new CountDownLatch(1).await(30, TimeUnit.SECONDS);
              } catch (InterruptedException e) {
                interrupted.countDown();
              }
              return Optional.empty();
            })
        .when(icons)
        .ability("skill_2");

    long start = System.nanoTime();
    limited.load();

    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(10));
    assertThat(interrupted.await(5, TimeUnit.SECONDS)).isTrue();
    assertThat(limited.signatures()).containsOnlyKeys(1L);
  }

  @Test
  void a_bug_in_a_download_is_not_hidden() {
    skills(1);
    IllegalArgumentException bug = new IllegalArgumentException("bug");
    doThrow(bug).when(icons).ability("skill_1");

    assertThatThrownBy(library::load).isInstanceOf(IllegalStateException.class).hasCause(bug);
  }
}
