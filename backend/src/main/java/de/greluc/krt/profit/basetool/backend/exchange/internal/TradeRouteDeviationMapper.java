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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeDeviationsDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeDeviationsDto.ExchangeTradeDifferenceDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeDeviationsDto.ExchangeTradeShipDeviationDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeDeviationsDto.ExchangeTradeStopDeviationDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeDeviationsDto.ExchangeTradeTradeDeviationDto;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteDeviations;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteDifference;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteShipDeviation;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStopDeviation;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteTradeDeviation;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/** Maps the deviations of an opened route to the exchange's form (REQ-TXCH-014). */
@RequiredArgsConstructor
final class TradeRouteDeviationMapper {

  private final TradeRouteNames names;

  /**
   * Maps deviations.
   *
   * @param deviations the deviations
   * @return the deviations for a client
   */
  @NotNull
  ExchangeTradeDeviationsDto deviations(@NotNull TradeRouteDeviations deviations) {
    return new ExchangeTradeDeviationsDto(
        deviations.computable(),
        difference(deviations.profit()),
        difference(deviations.seconds()),
        difference(deviations.profitPerHour()),
        deviations.stops().stream().map(this::stop).toList(),
        deviations.ships().stream().map(TradeRouteDeviationMapper::ship).toList(),
        deviations.changedDetours());
  }

  @NotNull
  private ExchangeTradeStopDeviationDto stop(@NotNull TradeRouteStopDeviation stop) {
    return new ExchangeTradeStopDeviationDto(
        stop.stop(), stop.obstacle(), stop.trades().stream().map(this::trade).toList());
  }

  @NotNull
  private ExchangeTradeTradeDeviationDto trade(@NotNull TradeRouteTradeDeviation trade) {
    return new ExchangeTradeTradeDeviationDto(
        names.commodity(trade.commodityId(), trade.commodityName()),
        trade.side(),
        trade.kinds().stream().sorted().toList(),
        trade.plannedScu(),
        trade.remainingScu(),
        difference(trade.price()),
        difference(trade.lastPrice()),
        trade.priceHighlighted());
  }

  @NotNull
  private static ExchangeTradeShipDeviationDto ship(@NotNull TradeRouteShipDeviation ship) {
    return new ExchangeTradeShipDeviationDto(
        ship.ship(),
        ship.kinds().stream().sorted().toList(),
        ship.plannedScuBefore(),
        ship.plannedScuNow(),
        ship.driveItemIdBefore(),
        ship.driveItemIdNow());
  }

  @NotNull
  private static ExchangeTradeDifferenceDto difference(@NotNull TradeRouteDifference difference) {
    return new ExchangeTradeDifferenceDto(
        TradeRouteMapper.auecOrNull(difference.before()),
        TradeRouteMapper.auecOrNull(difference.now()),
        difference.percent());
  }
}
