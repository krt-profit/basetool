/*
 * Profit Basetool - squadron-management web app.
 * Copyright (C) 2026 Lucas Greuloch
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package de.greluc.krt.profit.basetool.frontend.kernel.livesync;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.json.JsonMapper;

/**
 * Tests that a join and a change that meet are neither lost nor told twice (REQ-FE-015): one of
 * them is held in the middle, where it reads the clock, until the other one waits for it.
 */
class LiveSyncRoomsJoinTest {

  private static final LiveSyncTopic ROOM = LiveSyncTopic.parse("orders");

  private static final Duration PATIENCE = Duration.ofSeconds(10);

  private final AtomicLong nanos = new AtomicLong();
  private final AtomicBoolean holdsNextReading = new AtomicBoolean();
  private final CountDownLatch held = new CountDownLatch(1);
  private final CountDownLatch released = new CountDownLatch(1);
  private final LiveSyncClock clock = new LiveSyncClock(this::readNanos);
  private final WebSocketSession page = mock(WebSocketSession.class);

  private LiveSyncRooms rooms;

  @BeforeEach
  void openTheRooms() {
    when(page.isOpen()).thenReturn(true);
    SimpleMeterRegistry registry = new SimpleMeterRegistry();
    rooms =
        new LiveSyncRooms(
            new LiveSyncPresenceService(registry),
            new NoopLiveSyncFanout(),
            JsonMapper.builder().build(),
            registry,
            new LiveSyncChangeMemory(clock));
  }

  @Test
  void aJoinDuringAChange_waitsAndLearnsOfItByItsAnswerOnly() throws Exception {
    LiveSyncMark since = clock.now();
    FutureTask<LiveSyncChangeMemory.Answer> join =
        new FutureTask<>(() -> rooms.join(page, ROOM, since));
    FutureTask<Void> change = change();

    letMeet(change, join);

    assertThat(result(join).verdict()).isEqualTo(LiveSyncChangeMemory.Verdict.CHANGED);
    result(change);
    verify(page, never()).sendMessage(any());
  }

  @Test
  void aChangeDuringAJoin_waitsAndReachesThePageByItsFrameOnly() throws Exception {
    LiveSyncMark since = clock.now();
    FutureTask<LiveSyncChangeMemory.Answer> join =
        new FutureTask<>(() -> rooms.join(page, ROOM, since));
    FutureTask<Void> change = change();

    letMeet(join, change);

    assertThat(result(join).verdict()).isEqualTo(LiveSyncChangeMemory.Verdict.CURRENT);
    result(change);
    verify(page).sendMessage(any());
  }

  private FutureTask<Void> change() {
    return new FutureTask<>(() -> rooms.relayChanged(ROOM, List.of("queue"), null), null);
  }

  /**
   * Starts a task, holds it where it reads the clock, starts a second one, and releases the first
   * once the second waits for it.
   *
   * @param first the task held in the middle
   * @param second the task that meets it
   * @throws InterruptedException if interrupted while waiting for the clock read
   */
  private void letMeet(@NotNull FutureTask<?> first, @NotNull FutureTask<?> second)
      throws InterruptedException {
    holdsNextReading.set(true);
    Thread.ofPlatform().daemon().start(first);
    try {
      assertThat(held.await(PATIENCE.toSeconds(), TimeUnit.SECONDS)).isTrue();
      Thread waiting = Thread.ofPlatform().daemon().start(second);
      await("second task blocked on the room lock")
          .pollDelay(Duration.ZERO)
          .atMost(PATIENCE)
          .until(() -> waiting.getState() == Thread.State.BLOCKED);
    } finally {
      released.countDown();
    }
  }

  private static <T> T result(@NotNull FutureTask<T> task) throws Exception {
    return task.get(PATIENCE.toSeconds(), TimeUnit.SECONDS);
  }

  private long readNanos() {
    if (holdsNextReading.compareAndSet(true, false)) {
      held.countDown();
      try {
        released.await();
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new IllegalStateException(e);
      }
    }
    return nanos.addAndGet(1_000);
  }
}
