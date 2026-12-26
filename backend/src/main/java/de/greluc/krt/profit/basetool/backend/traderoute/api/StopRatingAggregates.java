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

import java.util.List;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Every aggregate of one data version.
 *
 * @param dataVersion the version they belong to
 * @param ratings the aggregates in a fixed order; an object without one has too few reports, or
 *     none
 */
public record StopRatingAggregates(
    @NotNull String dataVersion,
    @With @NotNull @Unmodifiable List<@NotNull RatingAggregate> ratings) {

  /** Copies the list. */
  public StopRatingAggregates {
    ratings = List.copyOf(ratings);
  }
}
