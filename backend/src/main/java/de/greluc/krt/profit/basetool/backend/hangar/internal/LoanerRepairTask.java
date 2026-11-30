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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import de.greluc.krt.profit.basetool.backend.platform.api.ScheduledJob;
import de.greluc.krt.profit.basetool.backend.platform.api.TaskMetrics;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs the daily loaner repair run at {@code app.hangar.loaner-reconcile.cron} (default 03:30 UTC,
 * REQ-HANGAR-036) as the {@code loaner_reconcile} job; {@code app.hangar.loaner-reconcile.enabled
 * =false} creates no bean, so neither the run nor its enabled gauge exists.
 */
@Component
@ConditionalOnProperty(
    prefix = "app.hangar.loaner-reconcile",
    name = "enabled",
    havingValue = "true",
    matchIfMissing = true)
@RequiredArgsConstructor
class LoanerRepairTask {

  private final LoanerRepairRun run;
  private final TaskMetrics taskMetrics;

  /**
   * Repairs every member's loaners as the {@code loaner_reconcile} job, whose items count the
   * members checked; a failure is recorded and swallowed by {@link TaskMetrics}.
   */
  @Scheduled(cron = "${app.hangar.loaner-reconcile.cron:0 30 3 * * *}", zone = "UTC")
  void repair() {
    taskMetrics.recordCounting(ScheduledJob.LOANER_RECONCILE, run::repairAll);
  }

  /**
   * Publishes {@code basetool_scheduled_job_enabled{task="loaner_reconcile"} = 1}, so {@code
   * ScheduledJobStale} can tell a disabled run from one that never succeeded.
   */
  @PostConstruct
  void publishEnabledGauge() {
    taskMetrics.markEnabled(ScheduledJob.LOANER_RECONCILE);
  }
}
