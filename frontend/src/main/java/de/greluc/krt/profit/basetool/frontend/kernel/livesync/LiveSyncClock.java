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

import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * The one clock the pages' marks and the relay's memory of changes read (REQ-FE-015). It is
 * monotonic, so setting the wall clock moves no mark, and starts at a random tick, so a mark does
 * not tell how long the instance has been running.
 */
@Component
public class LiveSyncClock {

  private static final SecureRandom RANDOM = new SecureRandom();

  private static final int INSTANCE_BYTES = 8;

  /** Leaves the ticks 15 digits, the most a mark holds, for more than a decade. */
  private static final long FIRST_TICK_BOUND = 500_000_000_000_000L;

  private final String instance;
  private final LongSupplier nanoClock;
  private final long startNanos;
  private final long firstTick;

  /** Starts the clock of this instance under a new random identifier, at a random tick. */
  public LiveSyncClock() {
    this(System::nanoTime);
  }

  /**
   * Starts a clock on a given nanosecond source.
   *
   * @param nanoClock the monotonic nanosecond source
   */
  LiveSyncClock(@NotNull LongSupplier nanoClock) {
    byte[] identifier = new byte[INSTANCE_BYTES];
    RANDOM.nextBytes(identifier);
    this.instance = HexFormat.of().formatHex(identifier);
    this.nanoClock = nanoClock;
    this.startNanos = nanoClock.getAsLong();
    this.firstTick = RANDOM.nextLong(FIRST_TICK_BOUND);
  }

  /**
   * Reads the nanosecond source, for measuring durations.
   *
   * @return its current value
   */
  long nanoTime() {
    return nanoClock.getAsLong();
  }

  /**
   * Reads the clock.
   *
   * @return the mark of this moment
   */
  @NotNull
  LiveSyncMark now() {
    long sinceStart = TimeUnit.NANOSECONDS.toMicros(nanoTime() - startNanos);
    return new LiveSyncMark(instance, firstTick + sinceStart);
  }
}
