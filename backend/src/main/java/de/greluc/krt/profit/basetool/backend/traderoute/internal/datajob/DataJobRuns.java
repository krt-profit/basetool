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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.datajob;

import de.greluc.krt.profit.basetool.backend.livesync.api.AdminDashboardLiveSync;
import de.greluc.krt.profit.basetool.backend.platform.api.ScheduledJob;
import java.time.Clock;
import java.time.Instant;
import java.util.function.IntSupplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Keeps how the route tool's own data jobs last ran and tells the open admin page. */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataJobRuns {

  private final DataJobRunRepository runs;
  private final AdminDashboardLiveSync liveSync;
  private final Clock clock;

  /**
   * Runs a job and stores how it ended, in a transaction of its own after the job's. A finished run
   * whose row cannot be stored is logged and stays a success.
   *
   * @param job the job
   * @param work the job's body, which returns what it worked on
   * @return what the body returned
   */
  public int recorded(@NotNull ScheduledJob job, @NotNull IntSupplier work) {
    Instant started = clock.instant();
    int items;
    try {
      items = work.getAsInt();
    } catch (RuntimeException failure) {
      try {
        store(job, started, true, 0);
      } catch (RuntimeException unstored) {
        failure.addSuppressed(unstored);
      }
      throw failure;
    }
    try {
      store(job, started, false, items);
    } catch (RuntimeException unstored) {
      log.warn("The data job {} finished, but its run could not be stored", job.label(), unstored);
    }
    return items;
  }

  private void store(
      @NotNull ScheduledJob job, @NotNull Instant started, boolean failed, int items) {
    runs.finished(job.label(), started, clock.instant(), failed, items);
    liveSync.syncStatusChanged();
  }
}
