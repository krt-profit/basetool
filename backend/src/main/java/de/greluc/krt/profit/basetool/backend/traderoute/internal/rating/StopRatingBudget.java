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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.rating;

import de.greluc.krt.profit.basetool.backend.kernel.RateLimitExceededException;
import de.greluc.krt.profit.basetool.backend.platform.api.KeyedWindowBudget;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingScale;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import java.time.Duration;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Limits how many reports a member makes within an hour, on the web and through clients together
 * (REQ-TRADE-117).
 */
@Component
class StopRatingBudget {

  private static final Duration PERIOD = Duration.ofHours(1);

  private final KeyedWindowBudget<UUID> budget;
  private final StopReportMetrics metrics;

  /**
   * Creates the budget.
   *
   * @param properties how many reports an hour allows
   * @param metrics counts the refusals
   */
  StopRatingBudget(@NotNull TradeRouteProperties properties, @NotNull StopReportMetrics metrics) {
    this.metrics = metrics;
    budget = new KeyedWindowBudget<>(properties.ratings().reportBudget(), PERIOD);
  }

  /**
   * Spends one report.
   *
   * @param memberId the member
   * @param scale what the report rates
   * @throws RateLimitExceededException when the hour's reports are used up
   */
  void spend(@NotNull UUID memberId, @NotNull RatingScale scale) {
    long wait = budget.spend(memberId);
    if (wait > 0) {
      metrics.count(scale, StopReportOutcome.BUDGET);
      throw new RateLimitExceededException("error.traderoute.rating.budget", wait);
    }
  }
}
