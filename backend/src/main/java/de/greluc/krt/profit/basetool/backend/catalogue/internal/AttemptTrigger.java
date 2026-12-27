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
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.Trigger;
import org.springframework.scheduling.TriggerContext;
import org.springframework.transaction.TransactionException;

/**
 * The Spring {@link Trigger} of a read that follows an {@link AttemptSchedule}: each time it is
 * asked, it places the next read from the last attempt stored in {@code external_sync_run}.
 */
@Slf4j
@RequiredArgsConstructor
public class AttemptTrigger implements Trigger {

  /** Computes the instant from the last attempt. */
  private final @NotNull AttemptSchedule schedule;

  /** Reads the last attempt the schedule counts from. */
  private final @NotNull Supplier<AttemptSchedule.@Nullable LastAttempt> lastAttempt;

  /** Draws the catch-up wait after downtime. */
  private final @NotNull RandomGenerator random;

  /**
   * Places the next read. When the last attempt cannot be read, the job stays alive: the next
   * firing follows as if there were none.
   *
   * @param context the scheduler's context, whose clock gives the current instant
   * @return the next read's instant
   */
  @Override
  public @NotNull Instant nextExecution(@NotNull TriggerContext context) {
    return schedule.nextRead(readLastAttempt(), context.getClock().instant(), random);
  }

  private AttemptSchedule.@Nullable LastAttempt readLastAttempt() {
    try {
      return lastAttempt.get();
    } catch (DataAccessException | TransactionException e) {
      log.warn("The last attempt could not be read; the next firing follows within the hour.", e);
      return null;
    }
  }
}
