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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.platform.api.ScheduledJob;
import de.greluc.krt.profit.basetool.backend.platform.api.TaskMetrics;
import jakarta.annotation.PostConstruct;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Nullable;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Repeats the loadout rechecks that failed or never ran after their catalogue change committed
 * (REQ-LXCH-003), every {@code app.loadouts.status-recheck.interval} (default five minutes), as the
 * {@code loadout_status_recheck} job; {@code app.loadouts.status-recheck.enabled=false} creates no
 * bean.
 */
@Slf4j
@Component
@ConditionalOnProperty(
    prefix = "app.loadouts.status-recheck",
    name = "enabled",
    havingValue = "true",
    matchIfMissing = true)
@RequiredArgsConstructor
class LoadoutStatusRecheckTask {

  private final LoadoutStatusRecheckRepository waiting;
  private final LoadoutStatusRechecks rechecks;
  private final TaskMetrics taskMetrics;

  /**
   * Settles every waiting recheck, each in a transaction of its own; the job's items count the
   * settled ones. One that fails stays, does not keep the others back and makes the run a failure.
   */
  @Scheduled(
      fixedDelayString = "${app.loadouts.status-recheck.interval:PT5M}",
      initialDelayString = "${app.loadouts.status-recheck.interval:PT5M}")
  void settleWaiting() {
    taskMetrics.recordCounting(ScheduledJob.LOADOUT_STATUS_RECHECK, this::settleAll);
  }

  /** Publishes {@code basetool_scheduled_job_enabled{task="loadout_status_recheck"} = 1}. */
  @PostConstruct
  void publishEnabledGauge() {
    taskMetrics.markEnabled(ScheduledJob.LOADOUT_STATUS_RECHECK);
  }

  private int settleAll() {
    int settled = 0;
    RuntimeException failure = null;
    for (UUID id : waiting.findWaiting()) {
      try {
        if (rechecks.settle(id)) {
          settled++;
        }
      } catch (RuntimeException e) {
        log.warn("Loadout status recheck {} failed and stays for the next run", id);
        failure = first(failure, e);
      }
    }
    if (failure != null) {
      throw failure;
    }
    return settled;
  }

  private static RuntimeException first(
      @Nullable RuntimeException earlier, RuntimeException failure) {
    if (earlier == null) {
      return failure;
    }
    earlier.addSuppressed(failure);
    return earlier;
  }
}
