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

import com.fasterxml.jackson.annotation.JsonInclude;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteDto.ExchangeTradeCautiousDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteDto.ExchangeTradeDurationDto;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The member's saved trade routes for a client (REQ-TXCH-017).
 *
 * @param items the routes, last opened first
 */
public record ExchangeSavedTradeRouteListDto(@NotNull List<ExchangeSavedTradeRouteItemDto> items) {

  /**
   * One saved route.
   *
   * @param id its id
   * @param name the member's name for it
   * @param note the member's note, or {@code null}
   * @param labelVersion the counter of name and note
   * @param contentVersion the counter of its content
   * @param lastOpenedAt when it was opened last, or saved
   * @param dataVersion the data version it was computed with last
   * @param dataAt when the prices of that data were last synced, absent once other data is in force
   * @param stops its stops in order
   * @param ships its ships by type
   * @param figuresWithheld whether its figures are withheld, since a loadout or hangar ship the
   *     client may not read counts in it
   * @param profit the profit in aUEC, or {@code null} when withheld
   * @param duration how long it takes, or {@code null} when withheld
   * @param profitPerHour the profit per hour, or {@code null} when withheld or without a duration
   * @param cautious what it earns with the safety margin, or {@code null} when withheld
   */
  public record ExchangeSavedTradeRouteItemDto(
      @NotNull UUID id,
      @NotNull String name,
      @Nullable String note,
      long labelVersion,
      long contentVersion,
      @NotNull Instant lastOpenedAt,
      @NotNull String dataVersion,
      @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable Instant dataAt,
      @NotNull List<ExchangeSavedTradeStopDto> stops,
      @NotNull List<ExchangeSavedTradeShipsDto> ships,
      boolean figuresWithheld,
      @Nullable Long profit,
      @Nullable ExchangeTradeDurationDto duration,
      @Nullable Long profitPerHour,
      @Nullable ExchangeTradeCautiousDto cautious) {}

  /**
   * A stop of a saved route.
   *
   * @param terminal its terminal
   * @param place its place
   */
  public record ExchangeSavedTradeStopDto(
      @NotNull ExchangeTradeNamedDto terminal, @NotNull ExchangeTradePlaceDto place) {}

  /**
   * The ships of one type a saved route counts with.
   *
   * @param shipTypeBt the ship type
   * @param count how many fly
   */
  public record ExchangeSavedTradeShipsDto(@NotNull UUID shipTypeBt, int count) {}
}
