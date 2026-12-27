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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.job;

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.metrics.RouteJobMetrics;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.metrics.RouteJobRefusal;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Limits how many route jobs a member starts within a clock minute, on every channel and replica
 * together (REQ-TRADE-042).
 */
@Component
@RequiredArgsConstructor
public class JobBudget {

  private static final String KEY = "budget:";
  private static final int SECONDS = 60;

  private final SharedStore store;
  private final TradeRouteProperties properties;
  private final RouteJobMetrics metrics;
  private final Clock clock;

  /**
   * Counts one start.
   *
   * @param memberId the member
   * @throws TradeRouteProblemException with {@code TRADE_ROUTE_BUDGET_EXCEEDED} when the minute's
   *     budget is used up
   */
  public void spend(@NotNull UUID memberId) {
    long second = clock.instant().getEpochSecond();
    long minute = second / SECONDS;
    long used = store.count(KEY + memberId + ":" + minute, Duration.ofMinutes(2));
    if (used > properties.jobs().budget()) {
      metrics.refused(RouteJobRefusal.BUDGET);
      throw TradeRouteProblemException.retryLater(
          TradeRouteProblemCode.TRADE_ROUTE_BUDGET_EXCEEDED,
          "error.traderoute.jobs.budget",
          Duration.ofSeconds(SECONDS - second % SECONDS));
    }
  }
}
