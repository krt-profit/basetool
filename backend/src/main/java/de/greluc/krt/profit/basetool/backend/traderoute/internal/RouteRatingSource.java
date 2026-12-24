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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteRatings;
import java.time.Instant;
import org.jetbrains.annotations.NotNull;

/** Gives the ratings a data version carries (REQ-TRADE-127). */
@FunctionalInterface
public interface RouteRatingSource {

  /**
   * Aggregates the counting reports as of the last full hour, so that every replica gets the same.
   *
   * @param now the time to aggregate at
   * @return the aggregates
   */
  @NotNull
  RouteRatings at(@NotNull Instant now);
}
