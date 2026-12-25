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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.math.BigDecimal;
import org.jetbrains.annotations.Nullable;

/**
 * How good the data and ratings of an offer must be (REQ-TRADE-026, REQ-TRADE-128).
 *
 * @param probablyAvailableOnly whether only probably available price rows count
 * @param maxDanger the highest mean danger of a place in half steps, or {@code null} for no limit
 * @param maxBugs the highest mean bug rating of a terminal in half steps, or {@code null} for no
 *     limit
 * @param minAvailabilityPercent the lowest availability of a commodity at a terminal in steps of
 *     ten percent, or {@code null} for no limit
 */
public record RouteOfferFilters(
    boolean probablyAvailableOnly,
    @Nullable
        @DecimalMin(RouteRequestLimits.LOWEST_MEAN)
        @DecimalMax(RouteRequestLimits.HIGHEST_MEAN)
        BigDecimal maxDanger,
    @Nullable
        @DecimalMin(RouteRequestLimits.LOWEST_MEAN)
        @DecimalMax(RouteRequestLimits.HIGHEST_MEAN)
        BigDecimal maxBugs,
    @Nullable @Min(RouteRequestLimits.LOWEST_PERCENT) @Max(RouteRequestLimits.HIGHEST_PERCENT)
        Integer minAvailabilityPercent) {

  /** The filters of a fresh form: no limit. */
  public static final RouteOfferFilters DEFAULT = new RouteOfferFilters(false, null, null, null);

  private static final BigDecimal LOWEST_MEAN = new BigDecimal(RouteRequestLimits.LOWEST_MEAN);
  private static final BigDecimal HIGHEST_MEAN = new BigDecimal(RouteRequestLimits.HIGHEST_MEAN);
  private static final BigDecimal MEAN_STEP = new BigDecimal(RouteRequestLimits.MEAN_STEP);

  /**
   * Whether the danger and bug limits lie on half steps and the availability on a step of ten
   * percent.
   *
   * @return {@code true} when every limit given does; one out of range is refused on its own
   */
  @JsonIgnore
  @Schema(hidden = true)
  @AssertTrue(message = "Danger and bugs move in half steps, availability in steps of ten percent")
  public boolean isOnStep() {
    return isHalfStep(maxDanger)
        && isHalfStep(maxBugs)
        && (minAvailabilityPercent == null
            || minAvailabilityPercent % RouteRequestLimits.PERCENT_STEP == 0);
  }

  // All constraints run, whatever the range check says; a remainder expands a huge exponent.
  private static boolean isHalfStep(@Nullable BigDecimal limit) {
    return limit == null
        || limit.compareTo(LOWEST_MEAN) < 0
        || limit.compareTo(HIGHEST_MEAN) > 0
        || limit.remainder(MEAN_STEP).signum() == 0;
  }
}
