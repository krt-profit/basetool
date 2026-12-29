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

import java.time.Duration;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Tests what {@link LiveSyncChangeMemory} says to a page about a room (REQ-FE-015). */
class LiveSyncChangeMemoryTest {

  private static final String ROOM = "orders";

  private final AtomicLong nanos = new AtomicLong();
  private final LiveSyncClock clock = new LiveSyncClock(nanos::get);
  private final LiveSyncChangeMemory memory = new LiveSyncChangeMemory(clock);

  @Test
  void aRoomNobodyChanged_isCurrent() {
    LiveSyncMark page = clock.now();
    pass(Duration.ofSeconds(3));

    assertThat(verdict(page)).isEqualTo(LiveSyncChangeMemory.Verdict.CURRENT);
  }

  @Test
  void aChangeInTheSameTick_countsAsMissed() {
    LiveSyncMark page = clock.now();
    memory.note(ROOM);

    assertThat(verdict(page)).isEqualTo(LiveSyncChangeMemory.Verdict.CHANGED);
  }

  @Test
  void theMarkAfterAChange_coversIt() {
    LiveSyncMark next = memory.note(ROOM);
    pass(Duration.ofSeconds(1));

    assertThat(verdict(next)).isEqualTo(LiveSyncChangeMemory.Verdict.CURRENT);
    assertThat(memory.since(ROOM, next).next().ticks()).isGreaterThan(next.ticks());
  }

  @Test
  void aChangeOfAnotherRoom_isNotMissed() {
    LiveSyncMark page = clock.now();
    memory.note("bank");

    assertThat(verdict(page)).isEqualTo(LiveSyncChangeMemory.Verdict.CURRENT);
  }

  @Test
  void noMark_anotherInstanceAndTheFuture_areUnknown() {
    LiveSyncMark now = clock.now();

    assertThat(verdict(null)).isEqualTo(LiveSyncChangeMemory.Verdict.UNKNOWN);
    assertThat(verdict(new LiveSyncClock(nanos::get).now()))
        .isEqualTo(LiveSyncChangeMemory.Verdict.UNKNOWN);
    assertThat(verdict(new LiveSyncMark(now.instance(), now.ticks() + 1)))
        .isEqualTo(LiveSyncChangeMemory.Verdict.UNKNOWN);
  }

  @Test
  void aMarkOlderThanTheWindow_isUnknown_andItsRoomsAreDropped() {
    LiveSyncMark page = clock.now();
    memory.note(ROOM);
    pass(LiveSyncChangeMemory.WINDOW);
    assertThat(verdict(page)).isEqualTo(LiveSyncChangeMemory.Verdict.CHANGED);

    pass(Duration.ofSeconds(1));
    memory.note("bank");

    assertThat(verdict(page)).isEqualTo(LiveSyncChangeMemory.Verdict.UNKNOWN);
    assertThat(memory.size()).isEqualTo(1);
  }

  @Test
  void beyondTheBound_theLongestUnchangedRoomGoesAndItsPagesReadAgain() {
    LiveSyncMark old = clock.now();
    memory.note(ROOM);
    for (int i = 0; i < LiveSyncChangeMemory.MAX_ROOMS; i++) {
      pass(Duration.ofNanos(1_000));
      memory.note("order:" + i);
    }

    assertThat(memory.size()).isEqualTo(LiveSyncChangeMemory.MAX_ROOMS);
    assertThat(verdict(old)).isEqualTo(LiveSyncChangeMemory.Verdict.UNKNOWN);
    assertThat(verdict(new LiveSyncMark(old.instance(), old.ticks() + 1)))
        .isEqualTo(LiveSyncChangeMemory.Verdict.CURRENT);
  }

  @Test
  void afterForgetting_everyRoomIsUnknownUpToThatMoment() {
    LiveSyncMark before = clock.now();
    memory.note("bank");
    memory.forgetAll();
    pass(Duration.ofNanos(1_000));
    LiveSyncMark after = clock.now();

    assertThat(memory.size()).isZero();
    assertThat(verdict(before)).isEqualTo(LiveSyncChangeMemory.Verdict.UNKNOWN);
    assertThat(verdict(after)).isEqualTo(LiveSyncChangeMemory.Verdict.CURRENT);
    memory.note(ROOM);
    assertThat(verdict(after)).isEqualTo(LiveSyncChangeMemory.Verdict.CHANGED);
  }

  @Test
  void aFreshClock_doesNotTellHowLongItHasBeenRunning() {
    Set<Long> firstTicks =
        IntStream.range(0, 20)
            .mapToObj(_ -> new LiveSyncClock(nanos::get).now().ticks())
            .collect(Collectors.toSet());

    assertThat(firstTicks).hasSizeGreaterThan(1);
  }

  @RepeatedTest(20)
  void aMark_survivesTheWayThroughAPage() {
    pass(Duration.ofDays(3_650));
    LiveSyncMark mark = clock.now();

    assertThat(LiveSyncMark.parse(mark.wire())).isEqualTo(mark);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "12",
        "0123456789abcdef",
        "0123456789abcdef.",
        "0123456789ABCDEF.1",
        "0123456789abcdef.-1",
        "0123456789abcdef.1234567890123456",
        "0123456789abcdef.1 "
      })
  void anythingElse_isNoMark(String raw) {
    assertThat(LiveSyncMark.parse(raw)).isNull();
  }

  private LiveSyncChangeMemory.Verdict verdict(LiveSyncMark since) {
    return memory.since(ROOM, since).verdict();
  }

  private void pass(@NotNull Duration time) {
    nanos.addAndGet(time.toNanos());
  }
}
