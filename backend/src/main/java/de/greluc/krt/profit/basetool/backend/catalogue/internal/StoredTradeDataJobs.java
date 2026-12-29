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

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeDataJob;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeDataJobReader;
import de.greluc.krt.profit.basetool.backend.platform.api.ScheduledJob;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Joins each job's schedule with the last run the catalogue recorded. */
@Component
@RequiredArgsConstructor
class StoredTradeDataJobs implements TradeDataJobReader {

  private final ExternalSyncRunRepository runs;
  private final CommodityPriceProperties prices;
  private final PriceRangeProperties ranges;
  private final UexProperties uex;

  @NotNull
  @Unmodifiable
  @Override
  @Transactional(readOnly = true)
  public List<TradeDataJob> jobs() {
    Duration daily = Duration.ofMillis(Long.parseLong(uex.schedulerDelay()));
    Map<SyncAggregate, ExternalSyncRun> latest =
        runs.findLatestAttempts().stream()
            .filter(run -> run.getSourceSystem() == SyncSourceSystem.UEX)
            .collect(Collectors.toMap(ExternalSyncRun::getAggregate, Function.identity()));
    return List.of(
        job(
            ScheduledJob.UEX_PRICE_SYNC,
            prices.interval(),
            latest.get(SyncAggregate.COMMODITY_PRICE)),
        job(
            ScheduledJob.UEX_PRICE_RANGE_SYNC,
            ranges.interval(),
            latest.get(SyncAggregate.COMMODITY_PRICE_RANGE)),
        job(ScheduledJob.UEX_DISTANCE_SYNC, daily, latest.get(SyncAggregate.ORBIT_DISTANCE)),
        job(ScheduledJob.UEX_JUMP_POINT_SYNC, daily, latest.get(SyncAggregate.JUMP_POINT)));
  }

  @NotNull
  private TradeDataJob job(
      @NotNull ScheduledJob job, @NotNull Duration interval, @Nullable ExternalSyncRun last) {
    return last == null
        ? new TradeDataJob(
            job.label(), interval.toSeconds(), uex.schedulerEnabled(), null, null, null, 0)
        : new TradeDataJob(
            job.label(),
            interval.toSeconds(),
            uex.schedulerEnabled(),
            last.getStartedAt(),
            last.getFinishedAt(),
            last.getStatus().name(),
            last.getApplied());
  }
}
