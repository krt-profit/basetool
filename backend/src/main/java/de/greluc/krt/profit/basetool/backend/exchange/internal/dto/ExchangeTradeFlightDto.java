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
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteDto.ExchangeTradeChangeDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteJobDto.ExchangeTradeJobShipDto;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The trade route the member flies (REQ-TXCH-018). Money is whole aUEC.
 *
 * @param id its id
 * @param source what it was started from
 * @param startedAt when it started
 * @param lastWriteAt when it was changed last, on any channel
 * @param step twice the index of the stop the convoy is at, one more on the leg after it
 * @param stepCounter the counter of its steps on and back
 * @param routeCounter the counter of stops, plan, marks and edits
 * @param request the request of the route, every reference by its Basetool id
 * @param frozenShipValues whether some ship counts with the values it was shared with
 * @param ships what it counts with for each ship, frozen at the start
 * @param route the whole route: what is done as it was, the rest as planned
 * @param dataVersion the data version the rest was planned with
 * @param dataAt when the prices of that data were last synced, absent once other data is in force
 * @param pricesChanged whether newer data waits for a re-plan
 * @param loadingJobs every purchase and sale of a ship at a stop, in flying order
 * @param shipStates how each ship stands, in the order of the ships
 * @param earned the margin of the ticked sales
 * @param planned the margin of the sales still to come
 * @param cautiousPlanned that margin with the safety margin of the request
 * @param aboardValue what the cargo aboard cost
 * @param undoSteps how many edits can be undone
 * @param redoSteps how many undone edits can be repeated
 * @param change what the re-plan of this very write changed, or {@code null} without one
 */
public record ExchangeTradeFlightDto(
    @NotNull UUID id,
    @NotNull ExchangeFlightSource source,
    @NotNull Instant startedAt,
    @NotNull Instant lastWriteAt,
    int step,
    int stepCounter,
    long routeCounter,
    @NotNull ExchangeTradeRouteRequestDto request,
    boolean frozenShipValues,
    @NotNull List<ExchangeTradeJobShipDto> ships,
    @NotNull ExchangeTradeRouteDto route,
    @NotNull String dataVersion,
    @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable Instant dataAt,
    boolean pricesChanged,
    @NotNull List<ExchangeTradeLoadingJobDto> loadingJobs,
    @NotNull List<ExchangeTradeShipStateDto> shipStates,
    long earned,
    long planned,
    long cautiousPlanned,
    long aboardValue,
    int undoSteps,
    int redoSteps,
    @Nullable ExchangeTradeChangeDto change) {

  /**
   * One purchase or sale of one commodity by one ship at one stop. Prices are aUEC per SCU.
   *
   * @param id its id
   * @param stop the index of the stop
   * @param ship the index of the ship
   * @param commodity the commodity, without a name when the catalogue lost it
   * @param side whether it is bought or sold
   * @param plannedScu the planned quantity
   * @param plannedPrice the planned price
   * @param actualScu what was traded, or {@code null} while nobody ticked it
   * @param actualPrice the actual price, or {@code null} while nobody ticked it
   * @param version its counter
   */
  public record ExchangeTradeLoadingJobDto(
      @NotNull UUID id,
      int stop,
      int ship,
      @NotNull ExchangeTradeNamedDto commodity,
      @NotNull TradeSide side,
      int plannedScu,
      long plannedPrice,
      @Nullable Integer actualScu,
      @Nullable Long actualPrice,
      long version) {}

  /**
   * How a ship stands.
   *
   * @param cash the aUEC at hand, or {@code null} for unlimited cash
   * @param aboard its cargo
   * @param gone whether the member no longer has the hangar ship
   * @param valuesChanged whether the ship gives other values today than the flight counts with
   */
  public record ExchangeTradeShipStateDto(
      @Nullable Long cash,
      @NotNull List<ExchangeTradeCargoDto> aboard,
      boolean gone,
      boolean valuesChanged) {}

  /**
   * Cargo aboard a ship.
   *
   * @param commodity the commodity
   * @param scu how much
   * @param value what it cost
   */
  public record ExchangeTradeCargoDto(
      @NotNull ExchangeTradeNamedDto commodity, int scu, long value) {}
}
