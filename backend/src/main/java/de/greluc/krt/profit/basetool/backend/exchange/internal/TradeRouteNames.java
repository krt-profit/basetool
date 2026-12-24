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

import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeNamedDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradePlaceDto;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Names the terminals, commodities and places of a route. */
interface TradeRouteNames {

  /**
   * Names a terminal.
   *
   * @param id its id
   * @param name the name the route carries
   * @return the terminal with its UEX id
   */
  @NotNull
  ExchangeTradeNamedDto terminal(@NotNull UUID id, @NotNull String name);

  /**
   * Names a terminal by its row.
   *
   * @param id its id
   * @return the terminal, or {@code null} when it is gone
   */
  @Nullable
  ExchangeTradeNamedDto terminal(@NotNull UUID id);

  /**
   * Names a commodity.
   *
   * @param id its id
   * @param name the name the route carries
   * @return the commodity with its UEX id
   */
  @NotNull
  ExchangeTradeNamedDto commodity(@NotNull UUID id, @NotNull String name);

  /**
   * Names a commodity by its row.
   *
   * @param id its id
   * @return the commodity, or {@code null} when it is gone
   */
  @Nullable
  ExchangeTradeNamedDto commodity(@NotNull UUID id);

  /**
   * Names the place of a stop.
   *
   * @param terminalId the stop's terminal
   * @param starmapObjectId the starmap object it is linked to, or {@code null}
   * @param name the name the route carries, used when the terminal is gone
   * @return the place
   */
  @NotNull
  ExchangeTradePlaceDto placeOf(
      @NotNull UUID terminalId, @Nullable UUID starmapObjectId, @NotNull String name);

  /**
   * Names a place on the way.
   *
   * @param starmapObjectId the starmap object
   * @return the place, or {@code null} when nothing names it
   */
  @Nullable
  ExchangeTradePlaceDto place(@NotNull UUID starmapObjectId);
}
