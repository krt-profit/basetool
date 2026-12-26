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

package de.greluc.krt.profit.basetool.backend.exchange.internal.dto;

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What the members report about places and terminals (REQ-TXCH-017).
 *
 * @param dataVersion the data version the aggregates belong to
 * @param places the rated places
 * @param terminals the rated terminals
 */
public record ExchangeStopRatingsDto(
    @NotNull String dataVersion,
    @NotNull List<ExchangeRatedPlaceDto> places,
    @NotNull List<ExchangeRatedTerminalDto> terminals) {

  /**
   * A rated place.
   *
   * @param place the place
   * @param danger its danger
   */
  public record ExchangeRatedPlaceDto(
      @NotNull ExchangeTradePlaceDto place, @NotNull ExchangeTradeRatingDto danger) {}

  /**
   * A rated terminal.
   *
   * @param terminal the terminal
   * @param bugs its bugs, or {@code null} when nobody rated them
   * @param availability the rated stocks and demands
   */
  public record ExchangeRatedTerminalDto(
      @NotNull ExchangeTradeNamedDto terminal,
      @Nullable ExchangeTradeRatingDto bugs,
      @NotNull List<ExchangeRatedOfferDto> availability) {}

  /**
   * The availability of a commodity.
   *
   * @param commodity the commodity
   * @param side the stock on the purchase side, the demand on the sale side
   * @param rating the reliability
   */
  public record ExchangeRatedOfferDto(
      @NotNull ExchangeTradeNamedDto commodity,
      @NotNull TradeSide side,
      @NotNull ExchangeTradeRatingDto rating) {}
}
