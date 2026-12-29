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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeMetricNames;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Counts the hangar's reads on the exchange by registered client and route (REQ-XCH-017,
 * REQ-OBS-011). Every label is a registry client id or a fixed enumeration, never an id or a path.
 */
@Component
@RequiredArgsConstructor
public class ExchangeHangarMetrics {

  private final MeterRegistry meterRegistry;

  /**
   * Counts one hangar page served.
   *
   * @param clientId the registry client id the relay bounded
   * @param route the hangar route
   */
  public void countRead(@NotNull String clientId, @NotNull HangarExchangeReadRoute route) {
    meterRegistry
        .counter(
            ExchangeMetricNames.EXCHANGE_HANGAR_READS,
            MetricNames.TAG_CLIENT_ID,
            clientId,
            ExchangeMetricNames.TAG_ROUTE,
            route.getTag())
        .increment();
  }

  /**
   * Counts a share a client started, once its transaction commits.
   *
   * @param clientId the registry client id the relay bounded
   */
  public void countShareStarted(@NotNull String clientId) {
    CommittedCount.of(
        meterRegistry.counter(
            ExchangeMetricNames.EXCHANGE_SHARES_CREATED, MetricNames.TAG_CLIENT_ID, clientId));
  }
}
