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
import static org.mockito.Mockito.mock;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.RepeatedTest;
import org.mockito.Mockito;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.json.JsonMapper;

/** Tests that a join and a change that meet are neither lost nor told twice (REQ-FE-015). */
class LiveSyncRoomsJoinTest {

  private static final LiveSyncTopic ROOM = LiveSyncTopic.parse("orders");

  @RepeatedTest(200)
  void aChangeThatMeetsAJoin_reachesThePageExactlyOnce() throws Exception {
    LiveSyncClock clock = new LiveSyncClock();
    SimpleMeterRegistry registry = new SimpleMeterRegistry();
    LiveSyncRooms rooms =
        new LiveSyncRooms(
            new LiveSyncPresenceService(registry),
            new NoopLiveSyncFanout(),
            JsonMapper.builder().build(),
            registry,
            new LiveSyncChangeMemory(clock));
    AtomicInteger relayed = new AtomicInteger();
    WebSocketSession page = mock(WebSocketSession.class);
    Mockito.when(page.isOpen()).thenReturn(true);
    Mockito.doAnswer(_ -> relayed.incrementAndGet()).when(page).sendMessage(Mockito.any());
    LiveSyncMark since = clock.now();
    CyclicBarrier together = new CyclicBarrier(2);

    LiveSyncChangeMemory.Answer answer;
    try (ExecutorService threads = Executors.newFixedThreadPool(2)) {
      Future<LiveSyncChangeMemory.Answer> join =
          threads.submit(() -> {
            together.await();
            return rooms.join(page, ROOM, since);
          });
      Future<?> change =
          threads.submit(() -> {
            together.await();
            rooms.relayChanged(ROOM, List.of("queue"), null);
            return null;
          });
      answer = join.get(10, TimeUnit.SECONDS);
      change.get(10, TimeUnit.SECONDS);
    }

    int told = answer.verdict() == LiveSyncChangeMemory.Verdict.CHANGED ? 1 : 0;
    assertThat(told + relayed.get()).isEqualTo(1);
  }
}
