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

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceAge;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import java.time.Instant;
import java.util.UUID;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One side of a commodity's price at a terminal that a route can use (REQ-TRADE-035).
 *
 * @param terminalId the terminal
 * @param commodityId the commodity
 * @param side what the route does with it there
 * @param price the expected price per SCU in hundredths of an aUEC
 * @param cautiousPrice the price per SCU a route is planned with, the expected one with the
 *     request's safety margin (REQ-TRADE-200)
 * @param lastPrice the price per SCU last reported, which no plan counts with
 * @param scu the SCU in stock for a purchase, the demand for a sale, or {@code null} when a sale's
 *     demand is unknown
 * @param age the price's age band, never expired
 * @param likely whether the stock or demand is probably there (REQ-TRADE-005)
 * @param reportedAt when the price was reported
 */
public record RouteOffer(
    @NotNull UUID terminalId,
    @NotNull UUID commodityId,
    @NotNull TradeSide side,
    long price,
    long cautiousPrice,
    long lastPrice,
    @With @Nullable Integer scu,
    @NotNull TradePriceAge age,
    boolean likely,
    @NotNull Instant reportedAt) {

  private static final int WHOLE_PERCENT = 100;

  /**
   * Makes an offer without a safety margin, last reported at its expected price.
   *
   * @param terminalId the terminal
   * @param commodityId the commodity
   * @param side what the route does with it there
   * @param price the expected price per SCU in hundredths of an aUEC
   * @param scu the stock or demand, or {@code null} when a sale's demand is unknown
   * @param age the price's age band
   * @param likely whether the stock or demand is probably there
   * @param reportedAt when the price was reported
   */
  public RouteOffer(
      @NotNull UUID terminalId,
      @NotNull UUID commodityId,
      @NotNull TradeSide side,
      long price,
      @Nullable Integer scu,
      @NotNull TradePriceAge age,
      boolean likely,
      @NotNull Instant reportedAt) {
    this(terminalId, commodityId, side, price, price, price, scu, age, likely, reportedAt);
  }

  /**
   * Plans with a safety margin: a purchase costs that much more, rounded up, and a sale brings that
   * much less, rounded down (REQ-TRADE-200).
   *
   * @param percent the margin in percent of the expected price, zero for none
   * @return the offer with its cautious price
   */
  @NotNull
  public RouteOffer withSafetyMargin(int percent) {
    long cautious =
        switch (side) {
          case PURCHASE ->
              Math.ceilDiv(
                  Math.multiplyExact(price, Math.addExact(WHOLE_PERCENT, percent)), WHOLE_PERCENT);
          case SALE ->
              Math.floorDiv(
                  Math.multiplyExact(price, Math.subtractExact(WHOLE_PERCENT, percent)),
                  WHOLE_PERCENT);
        };
    return new RouteOffer(
        terminalId, commodityId, side, price, cautious, lastPrice, scu, age, likely, reportedAt);
  }

  /**
   * Returns what one run may trade (REQ-TRADE-036).
   *
   * @param runs how often the route is to be flown
   * @return the SCU, or {@code null} when the demand is unknown
   */
  @Nullable
  public Integer scuPerRun(int runs) {
    return scu == null ? null : Integer.valueOf(scu / runs);
  }
}
