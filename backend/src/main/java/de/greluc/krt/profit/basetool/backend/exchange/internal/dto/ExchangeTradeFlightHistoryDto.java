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

import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteListDto.ExchangeSavedTradeShipsDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteListDto.ExchangeSavedTradeStopDto;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightOutcome;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightSourceKind;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The flights the member ended (REQ-TXCH-018).
 *
 * @param items the flights, the last ended first
 */
public record ExchangeTradeFlightHistoryDto(@NotNull List<ExchangeEndedTradeFlightDto> items) {

  /**
   * One ended flight. It holds no stop, leg or route time.
   *
   * @param id its id
   * @param source what it was started from
   * @param outcome how it ended
   * @param stopReached the number of the stop it ended at, counted from one
   * @param endedAt when it ended
   * @param stops its stops in order
   * @param ships its ships by type
   * @param figuresWithheld whether its figures are withheld, since a loadout or hangar ship the
   *     client may not read counts in it
   * @param earned the margin of the ticked sales in aUEC, or {@code null} when withheld
   * @param planned the profit planned at the start in aUEC, or {@code null} when withheld
   */
  public record ExchangeEndedTradeFlightDto(
      @NotNull UUID id,
      @NotNull FlightSourceKind source,
      @NotNull FlightOutcome outcome,
      int stopReached,
      @NotNull Instant endedAt,
      @NotNull List<ExchangeSavedTradeStopDto> stops,
      @NotNull List<ExchangeSavedTradeShipsDto> ships,
      boolean figuresWithheld,
      @Nullable Long earned,
      @Nullable Long planned) {}
}
