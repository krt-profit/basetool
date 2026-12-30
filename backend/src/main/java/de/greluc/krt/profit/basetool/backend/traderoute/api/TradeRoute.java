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
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One route as every channel shows it. Stops are named by their position, counted from zero in
 * flying order; amounts are aUEC and durations seconds.
 *
 * @param title its stops as one line of text (REQ-TRADE-079)
 * @param profit what all ships are expected to earn together
 * @param seconds the duration, or {@code null} with a leg of unknown time
 * @param profitPerHour the profit per hour, or {@code null} without a duration
 * @param capital the cash all ships need at the start together, at the cautious prices
 * @param revenue what all ships are expected to sell for
 * @param cautious what they earn with the safety margin, as expected when a stored route lacks it
 * @param runsCovered how often today's stock and known demand cover the route, or {@code null}
 *     without data (REQ-TRADE-036)
 * @param oldestPriceAt when the oldest price it uses was reported, or {@code null} without cargo
 * @param estimated whether the time of a leg or a stop is an estimate; the ships of the answer
 *     carry reasons of their own (REQ-TRADE-016)
 * @param roundTrip whether the last stop is the return to the first one
 * @param stops the stops, a round trip's return included
 * @param legs the leg to each stop after the first
 * @param lots which cargo is bought where and sold where
 * @param ships what each ship does, in the order of the request
 * @param marks what the member found sold out or unwanted
 * @param removedTerminalIds the terminals the member took off the route, which a search for better
 *     stops leaves out (REQ-TRADE-063)
 * @param missingForcedTerminalIds the forced terminals not on the route (REQ-TRADE-061)
 * @param change how the route differs from the one it was edited from, or {@code null} without one
 */
public record TradeRoute(
    @NotNull String title,
    @NotNull BigDecimal profit,
    @Nullable Double seconds,
    @Nullable BigDecimal profitPerHour,
    @NotNull BigDecimal capital,
    @NotNull BigDecimal revenue,
    CautiousEarnings cautious,
    @Nullable Integer runsCovered,
    @Nullable Instant oldestPriceAt,
    @With boolean estimated,
    boolean roundTrip,
    @With @NotNull @Unmodifiable List<TradeRouteStop> stops,
    @NotNull @Unmodifiable List<TradeRouteLeg> legs,
    @NotNull @Unmodifiable List<TradeRouteLot> lots,
    @NotNull @Unmodifiable List<TradeRouteShare> ships,
    @With @NotNull @Unmodifiable List<RouteMark> marks,
    @With @NotNull @Unmodifiable Set<UUID> removedTerminalIds,
    @NotNull @Unmodifiable Set<UUID> missingForcedTerminalIds,
    @With @Nullable TradeRouteChange change) {

  /** Copies the collections and fills in the cautious earnings a stored route lacks. */
  public TradeRoute {
    cautious = cautious == null ? new CautiousEarnings(profit, revenue, profitPerHour) : cautious;
    stops = List.copyOf(stops);
    legs = List.copyOf(legs);
    lots = List.copyOf(lots);
    ships = List.copyOf(ships);
    marks = List.copyOf(marks);
    removedTerminalIds = Set.copyOf(removedTerminalIds);
    missingForcedTerminalIds = Set.copyOf(missingForcedTerminalIds);
  }

  /**
   * Returns the stops without a round trip's return.
   *
   * @return the terminals in flying order, each once
   */
  @JsonIgnore
  @NotNull
  @Unmodifiable
  public List<TradeRouteStop> ownStops() {
    return roundTrip ? stops.subList(0, stops.size() - 1) : stops;
  }

  /**
   * Keeps the mark of an estimate only as far as the reader sees a reason for it, so that it gives
   * nothing away about a concealed drive (REQ-TRADE-104).
   *
   * @param told the ships as the reader sees them
   * @return the route, no estimate when a ship tells no drive and nothing told is estimated
   */
  @NotNull
  public TradeRoute toldWith(@NotNull List<RouteJobShip> told) {
    boolean lacksDrive = told.stream().anyMatch(ship -> ship.values().drive() == null);
    return lacksDrive && !tellsEstimate(told) ? withEstimated(false) : this;
  }

  private boolean tellsEstimate(@NotNull List<RouteJobShip> told) {
    return told.stream().anyMatch(ship -> ship.values().restOnEstimate())
        || stops.stream().anyMatch(stop -> !stop.estimates().isEmpty())
        || legs.stream().anyMatch(leg -> !leg.estimates().isEmpty());
  }
}
