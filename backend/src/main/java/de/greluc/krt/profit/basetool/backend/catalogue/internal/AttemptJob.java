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

import java.time.Clock;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.transaction.TransactionException;

/**
 * A job whose runs follow an {@link AttemptSchedule} and hold the {@link SyncCoordinator}.
 *
 * <p>The scheduler asks for the next firing as soon as it has handed one over, so while the run has
 * recorded nothing yet. A firing therefore runs the job only when a run is due and no earlier
 * firing still waits or runs.
 */
@Slf4j
@RequiredArgsConstructor
public class AttemptJob {

  /** The holder name the {@link SyncCoordinator} logs. */
  private final @NotNull String lockLabel;

  /** Places the runs. */
  private final @NotNull AttemptSchedule schedule;

  /** Reads the last attempt the schedule counts from. */
  private final @NotNull Supplier<AttemptSchedule.@Nullable LastAttempt> lastAttempt;

  /** Keeps the job apart from the syncs. */
  private final @NotNull SyncCoordinator syncCoordinator;

  /** Tells whether a run is due. */
  private final @NotNull Clock clock;

  private final AtomicBoolean firing = new AtomicBoolean();

  /**
   * Registers the job with an {@link AttemptTrigger} of its schedule.
   *
   * @param registrar the application's scheduled-task registrar
   * @param run one run of the job
   */
  public void register(@NotNull ScheduledTaskRegistrar registrar, @NotNull Runnable run) {
    registrar.addTriggerTask(
        () -> runIfDue(run),
        new AttemptTrigger(schedule, lastAttempt, RandomGenerator.getDefault()));
  }

  /**
   * Runs the job when a run is due, once a running sync has finished and a run is still due then. A
   * firing while an earlier one still waits or runs does nothing.
   *
   * @param run one run of the job
   */
  public void runIfDue(@NotNull Runnable run) {
    if (!firing.compareAndSet(false, true)) {
      return;
    }
    try {
      if (isDue()) {
        syncCoordinator.runExclusively(
            lockLabel,
            () -> {
              if (isDue()) {
                run.run();
              }
            });
      }
    } finally {
      firing.set(false);
    }
  }

  private boolean isDue() {
    try {
      return schedule.due(lastAttempt.get(), clock.instant());
    } catch (DataAccessException | TransactionException e) {
      log.warn("{} does not run: its last attempt could not be read.", lockLabel, e);
      return false;
    }
  }
}
