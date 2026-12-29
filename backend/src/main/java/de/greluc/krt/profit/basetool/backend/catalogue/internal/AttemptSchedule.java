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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import java.time.Duration;
import java.time.Instant;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.random.RandomGenerator;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Places the reads of an external source from the last stored attempt, spread at random.
 *
 * <p>The regular read falls one interval after the attempt's start, shifted by up to the spread
 * either way. The shift is drawn from a generator seeded with the attempt's id, so every restart
 * computes the same instant. When that instant has passed, the read follows a random 5 to 60
 * minutes after the computation.
 */
@RequiredArgsConstructor
public class AttemptSchedule {

  /** Shortest wait before a read whose regular instant has passed. */
  private static final Duration MIN_CATCH_UP = Duration.ofMinutes(5);

  /** Longest wait before a read whose regular instant has passed. */
  private static final Duration MAX_CATCH_UP = Duration.ofMinutes(60);

  /** The time from one read attempt to the next. */
  private final @NotNull Duration interval;

  /** The largest shift of a read, either way; shorter than half the interval. */
  private final @NotNull Duration spread;

  /**
   * Computes the regular instant of the read that follows an attempt.
   *
   * @param last the last read attempt
   * @return one interval after the attempt's start, shifted by the attempt's own offset
   */
  public @NotNull Instant regularNext(@NotNull LastAttempt last) {
    long spreadMillis = spread.toMillis();
    UUID id = last.id();
    long offset =
        new SplittableRandom(id.getMostSignificantBits() ^ id.getLeastSignificantBits())
            .nextLong(-spreadMillis, spreadMillis + 1);
    return last.startedAt().plus(interval).plusMillis(offset);
  }

  /**
   * Computes when the trigger fires next.
   *
   * @param last the last read attempt, or {@code null} when none was ever recorded
   * @param now the current instant
   * @param random the generator of the catch-up wait
   * @return the regular instant while it lies ahead, otherwise 5 to 60 minutes after {@code now}
   */
  public @NotNull Instant nextRead(
      @Nullable LastAttempt last, @NotNull Instant now, @NotNull RandomGenerator random) {
    if (last != null) {
      Instant regular = regularNext(last);
      if (regular.isAfter(now)) {
        return regular;
      }
    }
    return now.plusMillis(random.nextLong(MIN_CATCH_UP.toMillis(), MAX_CATCH_UP.toMillis() + 1));
  }

  /**
   * Whether a read is due, so a firing after a "read now" moved the regular instant reads nothing.
   *
   * @param last the last read attempt, or {@code null} when none was ever recorded
   * @param now the current instant
   * @return {@code true} without an attempt or once the regular instant has come
   */
  public boolean due(@Nullable LastAttempt last, @NotNull Instant now) {
    return last == null || !regularNext(last).isAfter(now);
  }

  /**
   * Whether a spread keeps the next read after the attempt it is placed from.
   *
   * @param interval the time from one attempt to the next, or {@code null} when it is missing
   * @param spread the largest shift, or {@code null} when it is missing
   * @return {@code true} when twice the spread is shorter than the interval or a value is missing
   */
  public static boolean spreadFits(@Nullable Duration interval, @Nullable Duration spread) {
    return interval == null || spread == null || spread.multipliedBy(2).compareTo(interval) < 0;
  }

  /**
   * The read attempt the schedule counts from.
   *
   * @param id the attempt's durable id, the seed of its shift
   * @param startedAt the attempt's actual start
   */
  public record LastAttempt(@NotNull UUID id, @NotNull Instant startedAt) {}
}
