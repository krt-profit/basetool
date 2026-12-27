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

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceAge;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What a route buys or sells of one commodity at a stop.
 *
 * @param commodityId the commodity
 * @param commodityName its name
 * @param side whether it is bought or sold
 * @param scu how much all ships trade together
 * @param scuPerShip how much each ship trades, in the order of the ships
 * @param price the price per SCU
 * @param offeredScu the stock or the demand, or {@code null} when the demand is unknown
 * @param age the age band of the price
 * @param reportedAt when the price was reported
 * @param likely whether the stock or the demand is probably there (REQ-TRADE-005)
 * @param availability how reliable the members found the shown stock or demand, or {@code null}
 *     with too few reports
 */
public record TradeRouteTrade(
    @NotNull UUID commodityId,
    @NotNull String commodityName,
    @NotNull TradeSide side,
    int scu,
    @NotNull @Unmodifiable List<Integer> scuPerShip,
    @NotNull BigDecimal price,
    @Nullable Integer offeredScu,
    @NotNull TradePriceAge age,
    @NotNull Instant reportedAt,
    boolean likely,
    @With @Nullable RatingAggregate availability) {

  /** Copies the list. */
  public TradeRouteTrade {
    scuPerShip = List.copyOf(scuPerShip);
  }

  /**
   * Replaces how much is traded at which price.
   *
   * @param perShip how much each ship trades
   * @param paid the price per SCU
   * @return the trade with these amounts
   */
  @NotNull
  public TradeRouteTrade withAmounts(@NotNull List<Integer> perShip, @NotNull BigDecimal paid) {
    return new TradeRouteTrade(
        commodityId,
        commodityName,
        side,
        perShip.stream().mapToInt(Integer::intValue).sum(),
        perShip,
        paid,
        offeredScu,
        age,
        reportedAt,
        likely,
        availability);
  }

  /**
   * Compares what is traded.
   *
   * @param other another trade at the same stop
   * @return whether both buy or both sell the same commodity
   */
  public boolean isLike(@NotNull TradeRouteTrade other) {
    return side == other.side && commodityId.equals(other.commodityId);
  }
}
