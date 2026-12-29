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

import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeFlightSource;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeFlightDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeFlightDto.ExchangeTradeCargoDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeFlightDto.ExchangeTradeLoadingJobDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeFlightDto.ExchangeTradeShipStateDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeFlightHistoryDto.ExchangeEndedTradeFlightDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeNamedDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteRequestDto;
import de.greluc.krt.profit.basetool.backend.traderoute.api.EndedFlightView;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightHistoryLine;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightLoadingJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Maps flights to the exchange's form (REQ-TXCH-018): codes and whole aUEC. */
final class TradeFlightMapper {

  private final TradeRouteNames names;
  private final TradeRouteMapper routes;

  /**
   * Creates the mapper of one answer.
   *
   * @param names names what the answer mentions
   */
  TradeFlightMapper(@NotNull TradeRouteNames names) {
    this.names = names;
    this.routes = new TradeRouteMapper(names);
  }

  /**
   * Maps the running flight.
   *
   * @param flight the flight
   * @param request its request for a client
   * @param dataAt when the prices of its data were last synced, or {@code null} when unknown
   * @return the flight for a client
   */
  @NotNull
  ExchangeTradeFlightDto flight(
      @NotNull MemberFlight flight,
      @NotNull ExchangeTradeRouteRequestDto request,
      @Nullable Instant dataAt) {
    return new ExchangeTradeFlightDto(
        flight.id(),
        ExchangeFlightSource.of(flight.sourceKind()),
        flight.startedAt(),
        flight.lastWriteAt(),
        flight.step(),
        flight.stepCounter(),
        flight.routeCounter(),
        request,
        TradeRouteRequestMapper.hasFrozenShips(flight.request()),
        TradeRouteJobAnswers.ships(flight.ships()),
        routes.route(0, flight.route(), flight.ships()),
        flight.dataVersion(),
        dataAt,
        flight.pricesChanged(),
        flight.loadingJobs().stream().map(this::loadingJob).toList(),
        flight.shipStates().stream().map(this::shipState).toList(),
        TradeRouteMapper.auec(flight.earned()),
        TradeRouteMapper.auec(flight.planned()),
        TradeRouteMapper.auec(flight.cautiousPlanned()),
        TradeRouteMapper.auec(flight.aboardValue()),
        flight.undoSteps(),
        flight.redoSteps(),
        flight.change() == null ? null : routes.change(flight.change()));
  }

  /**
   * Maps an ended flight.
   *
   * @param ended the flight
   * @param shown whether the client may read its figures
   * @return the flight for a client
   */
  @NotNull
  ExchangeEndedTradeFlightDto ended(@NotNull EndedFlightView ended, boolean shown) {
    FlightHistoryLine line = ended.flight().line();
    return new ExchangeEndedTradeFlightDto(
        line.id(),
        ExchangeFlightSource.of(line.sourceKind()),
        line.outcome(),
        line.stopReached(),
        line.endedAt(),
        routes.sequence(ended.flight().route()),
        TradeRouteMapper.shipsByType(ended.flight().ships()),
        !shown,
        shown ? TradeRouteMapper.auecOrNull(line.earned()) : null,
        shown ? TradeRouteMapper.auecOrNull(line.planned()) : null);
  }

  @NotNull
  private ExchangeTradeLoadingJobDto loadingJob(@NotNull FlightLoadingJob job) {
    return new ExchangeTradeLoadingJobDto(
        job.id(),
        job.stop(),
        job.ship(),
        commodity(job.commodityId(), job.commodityName()),
        job.side(),
        job.plannedScu(),
        TradeRouteMapper.auec(job.plannedPrice()),
        job.actualScu(),
        TradeRouteMapper.auecOrNull(job.actualPrice()),
        job.version());
  }

  @NotNull
  private ExchangeTradeShipStateDto shipState(@NotNull FlightShip ship) {
    return new ExchangeTradeShipStateDto(
        TradeRouteMapper.auecOrNull(ship.cash()),
        ship.aboard().stream()
            .map(cargo ->
                new ExchangeTradeCargoDto(
                    commodity(cargo.commodityId(), cargo.commodityName()),
                    cargo.scu(),
                    TradeRouteMapper.auec(cargo.value())))
            .toList(),
        ship.gone(),
        ship.valuesChanged());
  }

  /** Names a commodity; one the catalogue lost goes by its id. */
  @NotNull
  private ExchangeTradeNamedDto commodity(@NotNull UUID id, @Nullable String name) {
    return names.commodity(id, Objects.requireNonNullElseGet(name, id::toString));
  }
}
