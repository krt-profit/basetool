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

import java.time.Duration;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Remembers when each room was last told of a change, so a page that joins learns whether it missed
 * one since its state was read (REQ-FE-015).
 *
 * <p>It holds at most {@link #MAX_ROOMS} rooms and looks back no further than {@link #WINDOW}. What
 * it cannot vouch for is {@link Verdict#UNKNOWN}.
 */
@RequiredArgsConstructor
final class LiveSyncChangeMemory {

  /** The most rooms remembered; beyond it the room unchanged for longest is dropped. */
  static final int MAX_ROOMS = 10_000;

  /** How far back the memory answers. */
  static final Duration WINDOW = Duration.ofMinutes(15);

  private static final long WINDOW_TICKS = TimeUnit.NANOSECONDS.toMicros(WINDOW.toNanos());

  private final LiveSyncClock clock;

  /** The ticks of each room's last change, the longest unchanged room first. */
  private final Map<String, Long> lastChanges = new LinkedHashMap<>();

  /** Nothing is known up to these ticks. */
  private long forgottenUntil = -1;

  /** What the memory says about a room since a mark. */
  enum Verdict {
    /** The room was told of no change since the mark. */
    CURRENT,
    /** The room was told of a change at the mark or after it. */
    CHANGED,
    /** The memory cannot tell. */
    UNKNOWN
  }

  /**
   * What a joining page is told.
   *
   * @param verdict whether its room was told of a change since the page's mark
   * @param next the first mark after everything the room was told so far
   */
  record Answer(@NotNull Verdict verdict, @NotNull LiveSyncMark next) {}

  /**
   * Notes that a room is told of a change now.
   *
   * @param canonicalTopic the room
   * @return the first mark after the change
   */
  @NotNull
  synchronized LiveSyncMark note(@NotNull String canonicalTopic) {
    LiveSyncMark now = clock.now();
    lastChanges.remove(canonicalTopic);
    lastChanges.put(canonicalTopic, now.ticks());
    forget(now.ticks() - WINDOW_TICKS);
    return next(now);
  }

  /**
   * Tells whether a room was told of a change since a state was read.
   *
   * @param canonicalTopic the room
   * @param since the mark of that state, or {@code null} when the page named none
   * @return the answer, {@link Verdict#UNKNOWN} for no mark, one of another instance, one from the
   *     future and one older than the memory reaches
   */
  @NotNull
  synchronized Answer since(@NotNull String canonicalTopic, @Nullable LiveSyncMark since) {
    LiveSyncMark now = clock.now();
    return new Answer(verdict(canonicalTopic, since, now), next(now));
  }

  @NotNull
  private Verdict verdict(
      @NotNull String canonicalTopic, @Nullable LiveSyncMark since, @NotNull LiveSyncMark now) {
    if (since == null
        || !since.instance().equals(now.instance())
        || since.ticks() > now.ticks()
        || since.ticks() < now.ticks() - WINDOW_TICKS
        || since.ticks() <= forgottenUntil) {
      return Verdict.UNKNOWN;
    }
    Long changed = lastChanges.get(canonicalTopic);
    return changed == null || changed < since.ticks() ? Verdict.CURRENT : Verdict.CHANGED;
  }

  /** Forgets every change: every state read up to now is {@link Verdict#UNKNOWN}. */
  synchronized void forgetAll() {
    lastChanges.clear();
    forgottenUntil = clock.now().ticks();
  }

  /**
   * Counts the remembered rooms.
   *
   * @return the number of rooms
   */
  synchronized int size() {
    return lastChanges.size();
  }

  @NotNull
  private static LiveSyncMark next(@NotNull LiveSyncMark mark) {
    return new LiveSyncMark(mark.instance(), mark.ticks() + 1);
  }

  /**
   * Drops the rooms unchanged since before the window and, beyond the bound, the oldest ones.
   *
   * @param windowStart the ticks the window starts at
   */
  private void forget(long windowStart) {
    Iterator<Long> oldestFirst = lastChanges.values().iterator();
    while (oldestFirst.hasNext()) {
      long changed = oldestFirst.next();
      boolean full = lastChanges.size() > MAX_ROOMS;
      if (!full && changed >= windowStart) {
        return;
      }
      if (full) {
        forgottenUntil = changed;
      }
      oldestFirst.remove();
    }
  }
}
