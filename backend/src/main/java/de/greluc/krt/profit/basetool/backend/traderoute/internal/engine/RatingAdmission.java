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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingAggregate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteOfferFilters;
import java.math.BigDecimal;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Applies the rating thresholds of a request (REQ-TRADE-026, REQ-TRADE-128). An object without
 * reports, or with too few, passes every threshold.
 *
 * @param filters the request's thresholds
 */
public record RatingAdmission(@NotNull RouteOfferFilters filters) {

  /**
   * Whether a place's danger is acceptable.
   *
   * @param danger the place's aggregate, or {@code null} without reports
   * @return {@code false} when the mean exceeds the threshold
   */
  public boolean admitsDanger(@Nullable RatingAggregate danger) {
    return isAtMost(danger, filters.maxDanger());
  }

  /**
   * Whether a terminal's bugs are acceptable.
   *
   * @param bugs the terminal's aggregate, or {@code null} without reports
   * @return {@code false} when the mean exceeds the threshold
   */
  public boolean admitsBugs(@Nullable RatingAggregate bugs) {
    return isAtMost(bugs, filters.maxBugs());
  }

  /**
   * Whether a commodity's availability on one side of a terminal is acceptable.
   *
   * @param availability the aggregate in percent, or {@code null} without reports
   * @return {@code false} when the availability lies below the threshold
   */
  public boolean admitsAvailability(@Nullable RatingAggregate availability) {
    Integer threshold = filters.minAvailabilityPercent();
    return threshold == null
        || availability == null
        || !availability.conclusive()
        || availability.value().compareTo(BigDecimal.valueOf(threshold)) >= 0;
  }

  private static boolean isAtMost(
      @Nullable RatingAggregate aggregate, @Nullable BigDecimal threshold) {
    return threshold == null
        || aggregate == null
        || !aggregate.conclusive()
        || aggregate.value().compareTo(threshold) <= 0;
  }
}
