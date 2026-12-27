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

import java.time.Instant;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.scheduling.Trigger;
import org.springframework.scheduling.TriggerContext;

/**
 * The Spring {@link Trigger} of a read that follows an {@link AttemptSchedule}: each time it is
 * asked, it places the next read from the last attempt stored in {@code external_sync_run}.
 */
@RequiredArgsConstructor
public class AttemptTrigger implements Trigger {

  /** Computes the instant from the last attempt. */
  private final @NotNull AttemptSchedule schedule;

  /** Reads the last attempt the schedule counts from. */
  private final @NotNull Supplier<AttemptSchedule.@Nullable LastAttempt> lastAttempt;

  /** Draws the catch-up wait after downtime. */
  private final @NotNull RandomGenerator random;

  /**
   * Places the next read.
   *
   * @param context the scheduler's context, whose clock gives the current instant
   * @return the next read's instant
   */
  @Override
  public @NotNull Instant nextExecution(@NotNull TriggerContext context) {
    return schedule.nextRead(lastAttempt.get(), context.getClock().instant(), random);
  }
}
