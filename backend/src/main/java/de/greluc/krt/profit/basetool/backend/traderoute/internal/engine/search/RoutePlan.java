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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search;

import java.time.Instant;
import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A route a search found.
 *
 * @param stops the landings in flying order, a round trip's return included
 * @param legSeconds the flight time to each landing after the first, {@link LegTimes#UNKNOWN} where
 *     nothing tells it
 * @param lots which cargo is bought where and sold where
 * @param ships what each ship earns, in the order of the ships
 * @param runsCovered how often today's stock and known demand cover the route (REQ-TRADE-036)
 * @param oldestPrice when the oldest price it uses was reported, or {@code null} without cargo
 */
public record RoutePlan(
    @NotNull @Unmodifiable List<PlannedStop> stops,
    @NotNull @Unmodifiable List<Double> legSeconds,
    @NotNull @Unmodifiable List<RouteLot> lots,
    @NotNull @Unmodifiable List<ShipResult> ships,
    @NotNull OptionalInt runsCovered,
    @Nullable Instant oldestPrice) {

  /** Copies the lists. */
  public RoutePlan {
    stops = List.copyOf(stops);
    legSeconds = List.copyOf(legSeconds);
    lots = List.copyOf(lots);
    ships = List.copyOf(ships);
  }

  /**
   * Returns what all ships earn together with the safety margin, by which routes are ranked.
   *
   * @return hundredths of an aUEC
   */
  public long profit() {
    return ships.stream().mapToLong(ship -> ship.cautious().profit()).sum();
  }

  /**
   * Returns what all ships earn together at the expected prices.
   *
   * @return hundredths of an aUEC
   */
  public long expectedProfit() {
    return ships.stream().mapToLong(ship -> ship.expected().profit()).sum();
  }

  /**
   * Adds up the flights and the stops (REQ-TRADE-009).
   *
   * @return the seconds, or nothing with a leg of unknown time
   */
  @NotNull
  public OptionalDouble seconds() {
    double flown = legSeconds.stream().mapToDouble(Double::doubleValue).sum();
    double stopped =
        stops.stream()
            .mapToDouble(
                stop -> stop.overheadSeconds() + stop.surchargeSeconds() + stop.loadingSeconds())
            .sum();
    return Double.isNaN(flown) ? OptionalDouble.empty() : OptionalDouble.of(flown + stopped);
  }
}
