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

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What the counting reports of all members say about one object (REQ-TRADE-124 to REQ-TRADE-126).
 *
 * @param object what they rate
 * @param value the mean of danger or bugs with one decimal, or the reliability in whole percent
 * @param members how many members' reports count
 * @param conclusive whether enough members reported for a threshold to apply (REQ-TRADE-125)
 * @param ageDays how many calendar days in UTC ago the newest report was made
 * @param distribution the share of each value in the order of the scale
 */
public record RatingAggregate(
    @NotNull RatingObject object,
    @Schema(description = "The mean with one decimal, or the reliability in whole percent.")
        @NotNull
        BigDecimal value,
    int members,
    boolean conclusive,
    int ageDays,
    @NotNull @Unmodifiable List<@NotNull RatingShare> distribution) {

  /** Copies the shares. */
  public RatingAggregate {
    distribution = List.copyOf(distribution);
  }
}
