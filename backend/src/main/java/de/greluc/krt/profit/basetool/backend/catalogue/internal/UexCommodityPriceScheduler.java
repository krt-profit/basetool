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

import de.greluc.krt.profit.basetool.backend.platform.api.AsyncConfig;
import de.greluc.krt.profit.basetool.backend.platform.api.ScheduledJob;
import de.greluc.krt.profit.basetool.backend.platform.api.TaskMetrics;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs the commodity price job every {@code traderoute.prices.interval}, whatever the route tool's
 * switch says: the material price lists read the same rows (REQ-TRADE-002, REQ-TRADE-169).
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
    prefix = "krt.uex",
    name = "scheduler-enabled",
    havingValue = "true",
    matchIfMissing = true)
public class UexCommodityPriceScheduler {

  private final UexCommodityPriceSyncService prices;
  private final UexJobRunner runner;
  private final TaskMetrics taskMetrics;

  /** Stores the prices UEX lists for every commodity and terminal. */
  @Async(AsyncConfig.UEX_EXECUTOR)
  @Scheduled(
      fixedDelayString =
          "${traderoute.prices.interval:" + CommodityPriceProperties.DEFAULT_INTERVAL + "}",
      initialDelayString =
          "${traderoute.prices.initial-delay:"
              + CommodityPriceProperties.DEFAULT_INITIAL_DELAY
              + "}")
  public void syncPrices() {
    runner.run(
        "UEX commodity prices",
        ScheduledJob.UEX_PRICE_SYNC,
        SyncAggregate.COMMODITY_PRICE,
        prices::syncCommodityPrices);
  }

  /** Publishes {@code basetool_scheduled_job_enabled{task="uex_price_sync"} = 1}. */
  @PostConstruct
  void publishEnabledGauge() {
    taskMetrics.markEnabled(ScheduledJob.UEX_PRICE_SYNC);
  }
}
