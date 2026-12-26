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
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The aggregates of one data version (REQ-TRADE-127).
 *
 * @param byObject the aggregate of each object enough members report on
 */
public record RouteRatings(@NotNull @Unmodifiable Map<RatingObject, RatingAggregate> byObject) {

  /** The ratings when nothing has enough reports. */
  public static final RouteRatings NONE = new RouteRatings(Map.of());

  /** Copies the map. */
  public RouteRatings {
    byObject = Map.copyOf(byObject);
  }

  /**
   * Finds the danger of a terminal's place.
   *
   * @param terminal the terminal
   * @return the aggregate, or {@code null} with too few reports or without a place
   */
  @Nullable
  public RatingAggregate dangerAt(@NotNull RouteTerminal terminal) {
    return terminal.placeId() == null
        ? null
        : byObject.get(RatingObject.danger(terminal.placeId()));
  }

  /**
   * Finds the bugs of a terminal.
   *
   * @param terminalId the terminal
   * @return the aggregate, or {@code null} with too few reports
   */
  @Nullable
  public RatingAggregate bugsOf(@NotNull UUID terminalId) {
    return byObject.get(RatingObject.bugs(terminalId));
  }

  /**
   * Finds how reliable the shown stock or demand of an offer is.
   *
   * @param offer the offer
   * @return the aggregate, or {@code null} with too few reports
   */
  @Nullable
  public RatingAggregate availabilityOf(@NotNull RouteOffer offer) {
    return availabilityOf(offer.terminalId(), offer.commodityId(), offer.side());
  }

  /**
   * Finds how reliable the shown stock or demand of a commodity is.
   *
   * @param terminalId the terminal
   * @param commodityId the commodity
   * @param side whether the route buys or sells it there
   * @return the aggregate, or {@code null} without a report
   */
  @Nullable
  public RatingAggregate availabilityOf(
      @NotNull UUID terminalId, @NotNull UUID commodityId, @NotNull TradeSide side) {
    return byObject.get(RatingObject.availability(terminalId, commodityId, side));
  }
}
