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

import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeJobStatus;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteJobDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteJobDto.ExchangeTradeJobLoadoutDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteJobDto.ExchangeTradeJobShipDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteJobDto.ExchangeTradeRouteResultDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteJobDto.ExchangeTradeStandInDto;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobLoadout;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobStatus;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteAlternative;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteCandidates;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteDeviations;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import de.greluc.krt.profit.basetool.backend.traderoute.api.UnknownRouteReference;
import java.util.List;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/** Shows a route job to the client that owns it (REQ-TXCH-013). */
@Component
@RequiredArgsConstructor
class TradeRouteJobAnswers {

  private final TradeRouteNameReader names;
  private final TradeRouteRequestMapper requests;

  /**
   * Maps a job.
   *
   * @param job the job
   * @param loadouts what the client may do with the member's loadouts
   * @return the job for its client
   */
  @NotNull
  ExchangeTradeRouteJobDto job(@NotNull RouteJob job, @NotNull TradeRouteLoadoutAccess loadouts) {
    TradeRouteResult found = job.result();
    boolean flightChanged =
        found != null && found.refusal() == TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_CHANGED;
    TradeRouteResult result = flightChanged ? null : found;
    return new ExchangeTradeRouteJobDto(
        job.id(),
        job.kind(),
        flightChanged ? ExchangeTradeJobStatus.FLIGHT_CHANGED : statusOf(job.status()),
        job.createdAt(),
        job.startedAt(),
        job.endedAt(),
        job.deadlineSeconds(),
        requests.shown(job.request(), loadouts),
        ships(job.ships()),
        job.ships().stream().allMatch(TradeRouteJobAnswers::isWithoutStoredLoadout),
        TradeRouteRequestMapper.hasFrozenShips(job.request()),
        job.vanished(),
        job.ahead(),
        job.improvements(),
        result == null ? null : names.named(known -> result(result, job.ships(), known)));
  }

  /**
   * Maps the ships a route counts with.
   *
   * @param ships the ships
   * @return the ships for a client
   */
  @NotNull
  @Unmodifiable
  static List<ExchangeTradeJobShipDto> ships(@NotNull List<RouteJobShip> ships) {
    return ships.stream()
        .map(ship ->
            new ExchangeTradeJobShipDto(
                ship.shipTypeId(),
                ship.hangarShipId(),
                ship.plannedScu(),
                ship.driveItemId(),
                loadout(ship)))
        .toList();
  }

  private static boolean isWithoutStoredLoadout(@NotNull RouteJobShip ship) {
    return ship.loadout() == null || ship.loadout().loadoutId() == null;
  }

  /** Tells what a stored loadout means for a ship; the default one leaves no mark. */
  @Nullable
  private static ExchangeTradeJobLoadoutDto loadout(@NotNull RouteJobShip ship) {
    RouteJobLoadout loadout = ship.loadout();
    if (loadout == null || (isWithoutStoredLoadout(ship) && !loadout.chosenGone())) {
      return null;
    }
    RouteShipDrive drive = ship.values().drive();
    return new ExchangeTradeJobLoadoutDto(
        loadout.loadoutId(),
        loadout.chosenGone(),
        drive != null && drive.crafted(),
        loadout.standIns().stream()
            .map(part -> new ExchangeTradeStandInDto(part.slot(), part.kind(), part.reason()))
            .toList());
  }

  @NotNull
  private static ExchangeTradeJobStatus statusOf(@NotNull RouteJobStatus status) {
    return switch (status) {
      case QUEUED -> ExchangeTradeJobStatus.QUEUED;
      case RUNNING -> ExchangeTradeJobStatus.RUNNING;
      case COMPLETED -> ExchangeTradeJobStatus.COMPLETED;
      case DEADLINE -> ExchangeTradeJobStatus.DEADLINE;
      case STOPPED -> ExchangeTradeJobStatus.STOPPED;
      case DISCARDED -> ExchangeTradeJobStatus.DISCARDED;
      case ABORTED -> ExchangeTradeJobStatus.ABORTED;
    };
  }

  @NotNull
  private static ExchangeTradeRouteResultDto result(
      @NotNull TradeRouteResult result,
      @NotNull List<RouteJobShip> ships,
      @NotNull TradeRouteNames known) {
    TradeRouteMapper mapper = new TradeRouteMapper(known);
    TradeRouteChoiceMapper choices = new TradeRouteChoiceMapper(known);
    TradeRouteCandidates candidates = result.candidates();
    List<TradeRouteAlternative> alternatives = result.alternatives();
    TradeRouteDeviations deviations = result.deviations();
    UnknownRouteReference unknown = result.unknownReference();
    return new ExchangeTradeRouteResultDto(
        result.dataVersion(),
        result.dataAt(),
        IntStream.range(0, result.routes().size())
            .mapToObj(index -> mapper.route(index, result.routes().get(index), ships))
            .toList(),
        candidates == null ? null : choices.candidates(candidates),
        alternatives == null ? null : choices.alternatives(alternatives),
        result.refusal(),
        unknown == null ? null : unknown.id(),
        deviations == null ? null : new TradeRouteDeviationMapper(known).deviations(deviations));
  }
}
