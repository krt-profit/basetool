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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import java.time.Duration;
import java.time.Instant;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.random.RandomGenerator;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Places the loaner matrix read from the last stored read attempt, "read now" included
 * (REQ-HANGAR-024).
 *
 * <p>The regular read falls one interval after the attempt's start, shifted by up to the spread
 * either way. The shift is drawn from a generator seeded with the attempt's id, so every restart
 * computes the same instant. When that instant has passed, the read follows a random 5 to 60
 * minutes after the computation.
 */
@Component
@RequiredArgsConstructor
public class LoanerMatrixSchedule {

  /** Shortest wait before a read whose regular instant has passed. */
  static final Duration MIN_CATCH_UP = Duration.ofMinutes(5);

  /** Longest wait before a read whose regular instant has passed. */
  static final Duration MAX_CATCH_UP = Duration.ofMinutes(60);

  /** The interval and the spread of the read. */
  private final LoanerMatrixProperties properties;

  /**
   * Computes the regular instant of the read that follows an attempt.
   *
   * @param last the last read attempt
   * @return one interval after the attempt's start, shifted by the attempt's own offset
   */
  public @NotNull Instant regularNext(@NotNull LastAttempt last) {
    long spreadMillis = properties.spread().toMillis();
    UUID id = last.id();
    long offset =
        new SplittableRandom(id.getMostSignificantBits() ^ id.getLeastSignificantBits())
            .nextLong(-spreadMillis, spreadMillis + 1);
    return last.startedAt().plus(properties.interval()).plusMillis(offset);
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
   * The read attempt the schedule counts from.
   *
   * @param id the attempt's durable id, the seed of its shift
   * @param startedAt the attempt's actual start
   */
  public record LastAttempt(@NotNull UUID id, @NotNull Instant startedAt) {}
}
