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

import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeFlightDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeFlightHistoryDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeFlightWriteDto.ExchangeTradeFlightCounterDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeFlightWriteDto.ExchangeTradeFlightEntryDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeFlightWriteDto.ExchangeTradeFlightMarksDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeFlightWriteDto.ExchangeTradeFlightPositionDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeFlightWriteDto.ExchangeTradeFlightStartDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeFlightWriteDto.ExchangeTradeFlightTickDto;
import de.greluc.krt.profit.basetool.backend.traderoute.api.EndedFlightView;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightLoadingJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightMarksRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightStepRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightTickRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightView;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlights;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteMark;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Serves the member's personal flight and its history to a client (REQ-TXCH-018). Every rule is the
 * route tool's; a flight with a loadout or a hangar ship the client may not read stays closed.
 */
@Service
@RequiredArgsConstructor
public class ExchangeTradeFlightService {

  private final MemberFlights flights;
  private final TradeRouteLoadouts loadouts;
  private final TradeRouteRequestMapper requests;
  private final TradeRouteReferenceReader references;
  private final TradeRouteNameReader names;

  /**
   * Reads the running flight.
   *
   * @param caller the acting member and client
   * @param authentication the same caller with its capabilities
   * @return the flight
   */
  @NotNull
  @Transactional(readOnly = true)
  public ExchangeTradeFlightDto read(
      @NotNull ExchangeCaller caller, @NotNull Authentication authentication) {
    return shown(authentication, flights.read(caller.member()));
  }

  /**
   * Lists the ended flights.
   *
   * @param caller the acting member and client
   * @return the flights, the last ended first
   */
  @NotNull
  @Transactional(readOnly = true)
  public ExchangeTradeFlightHistoryDto history(@NotNull ExchangeCaller caller) {
    List<EndedFlightView> ended = flights.history(caller.member());
    return names.named(known -> {
      TradeFlightMapper mapper = new TradeFlightMapper(known);
      return new ExchangeTradeFlightHistoryDto(
          ended.stream().map(flight -> mapper.ended(flight, loadouts.isShowable(flight))).toList());
    });
  }

  /**
   * Starts a flight on a route a job of the client found.
   *
   * @param caller the acting member and client
   * @param body the job's route
   * @param authentication the same caller with its capabilities
   * @return the flight
   */
  @NotNull
  @Transactional
  public ExchangeTradeFlightDto start(
      @NotNull ExchangeCaller caller,
      @NotNull ExchangeTradeFlightStartDto body,
      @NotNull Authentication authentication) {
    return shown(
        authentication,
        flights.start(
            caller.member(), TradeRouteChannel.of(caller), body.jobId(), body.routeIndex()));
  }

  /**
   * Moves the convoy one step.
   *
   * @param caller the acting member and client
   * @param body the step
   * @param authentication the same caller with its capabilities
   * @return the flight
   */
  @NotNull
  @Transactional
  public ExchangeTradeFlightDto step(
      @NotNull ExchangeCaller caller,
      @NotNull ExchangeTradeFlightPositionDto body,
      @NotNull Authentication authentication) {
    requireReadable(caller, authentication);
    return shown(
        authentication,
        flights.step(
            caller.member(),
            TradeRouteChannel.of(caller),
            body.flightId(),
            new FlightStepRequest(body.fromStep(), body.toStep())));
  }

  /**
   * Ticks or unticks a loading job.
   *
   * @param caller the acting member and client
   * @param loadingId the loading job
   * @param body what was traded
   * @param authentication the same caller with its capabilities
   * @return the flight with the difference a re-plan of the rest made
   */
  @NotNull
  @Transactional
  public ExchangeTradeFlightDto tick(
      @NotNull ExchangeCaller caller,
      @NotNull UUID loadingId,
      @NotNull ExchangeTradeFlightTickDto body,
      @NotNull Authentication authentication) {
    FlightView seen = requireReadable(caller, authentication);
    return shown(
        authentication,
        TradeRouteLookups.flight(() ->
            flights.tick(
                caller.member(),
                TradeRouteChannel.of(caller),
                loadingId,
                new FlightTickRequest(
                    body.ticked(),
                    body.actualScu(),
                    priceOf(body.actualPrice(), seen, loadingId),
                    body.version()))));
  }

  /**
   * Replaces every mark of the flight.
   *
   * @param caller the acting member and client
   * @param body the marks
   * @param authentication the same caller with its capabilities
   * @return the flight
   */
  @NotNull
  @Transactional
  public ExchangeTradeFlightDto mark(
      @NotNull ExchangeCaller caller,
      @NotNull ExchangeTradeFlightMarksDto body,
      @NotNull Authentication authentication) {
    requireReadable(caller, authentication);
    TradeRouteReferenceReader.Resolved<List<RouteMark>> marks =
        references.resolve(
            known -> Objects.requireNonNull(TradeRouteStepMapper.marks(body.marks(), known)));
    return shown(
        authentication,
        marks.calling(() ->
            flights.mark(
                caller.member(),
                TradeRouteChannel.of(caller),
                body.flightId(),
                new FlightMarksRequest(marks.value(), body.routeCounter()))));
  }

  /**
   * Takes back the last edit since the last tick.
   *
   * @param caller the acting member and client
   * @param body the flight and its route counter
   * @param authentication the same caller with its capabilities
   * @return the flight
   */
  @NotNull
  @Transactional
  public ExchangeTradeFlightDto undo(
      @NotNull ExchangeCaller caller,
      @NotNull ExchangeTradeFlightCounterDto body,
      @NotNull Authentication authentication) {
    requireReadable(caller, authentication);
    return shown(
        authentication,
        flights.undo(
            caller.member(), TradeRouteChannel.of(caller), body.flightId(), body.routeCounter()));
  }

  /**
   * Repeats the last edit that was taken back.
   *
   * @param caller the acting member and client
   * @param body the flight and its route counter
   * @param authentication the same caller with its capabilities
   * @return the flight
   */
  @NotNull
  @Transactional
  public ExchangeTradeFlightDto redo(
      @NotNull ExchangeCaller caller,
      @NotNull ExchangeTradeFlightCounterDto body,
      @NotNull Authentication authentication) {
    requireReadable(caller, authentication);
    return shown(
        authentication,
        flights.redo(
            caller.member(), TradeRouteChannel.of(caller), body.flightId(), body.routeCounter()));
  }

  /**
   * Completes the flight at its last stop.
   *
   * @param caller the acting member and client
   * @param body the flight and its route counter
   * @param authentication the same caller with its capabilities
   * @return the entry of the history
   */
  @NotNull
  @Transactional
  public ExchangeTradeFlightEntryDto finish(
      @NotNull ExchangeCaller caller,
      @NotNull ExchangeTradeFlightCounterDto body,
      @NotNull Authentication authentication) {
    requireReadable(caller, authentication);
    return new ExchangeTradeFlightEntryDto(
        flights.finish(
            caller.member(), TradeRouteChannel.of(caller), body.flightId(), body.routeCounter()));
  }

  /**
   * Gives the flight up.
   *
   * @param caller the acting member and client
   * @param body the flight and its route counter
   * @param authentication the same caller with its capabilities
   * @return the entry of the history
   */
  @NotNull
  @Transactional
  public ExchangeTradeFlightEntryDto abandon(
      @NotNull ExchangeCaller caller,
      @NotNull ExchangeTradeFlightCounterDto body,
      @NotNull Authentication authentication) {
    requireReadable(caller, authentication);
    return new ExchangeTradeFlightEntryDto(
        flights.abandon(
            caller.member(), TradeRouteChannel.of(caller), body.flightId(), body.routeCounter()));
  }

  /**
   * Deletes an ended flight for good.
   *
   * @param caller the acting member and client
   * @param entryId the entry of the history
   * @return the id it had
   */
  @NotNull
  @Transactional
  public ExchangeTradeFlightEntryDto deleteEnded(
      @NotNull ExchangeCaller caller, @NotNull UUID entryId) {
    EndedFlightView ended = TradeRouteLookups.flight(() -> flights.ended(caller.member(), entryId));
    loadouts.requireShowable(ended);
    flights.deleteEnded(caller.member(), entryId);
    return new ExchangeTradeFlightEntryDto(entryId);
  }

  @NotNull
  private FlightView requireReadable(
      @NotNull ExchangeCaller caller, @NotNull Authentication authentication) {
    return requireReadable(flights.read(caller.member()), authentication);
  }

  @NotNull
  private FlightView requireReadable(
      @NotNull FlightView view, @NotNull Authentication authentication) {
    requests.requireShipsOf(view.flight().request(), authentication);
    return loadouts.requireShowable(view);
  }

  @NotNull
  private ExchangeTradeFlightDto shown(
      @NotNull Authentication authentication, @NotNull FlightView view) {
    FlightView showable = requireReadable(view, authentication);
    return names.named(known ->
        new TradeFlightMapper(known)
            .flight(showable.flight(), requests.shown(showable.flight().request())));
  }

  /** Takes the planned price as planned, although a client only sees it in whole aUEC. */
  @Nullable
  private static BigDecimal priceOf(
      @Nullable Long asked, @NotNull FlightView seen, @NotNull UUID loadingId) {
    return asked == null || isPlannedPrice(asked, seen, loadingId)
        ? null
        : BigDecimal.valueOf(asked);
  }

  private static boolean isPlannedPrice(
      long asked, @NotNull FlightView seen, @NotNull UUID loadingId) {
    return seen.flight().loadingJobs().stream()
        .filter(job -> job.id().equals(loadingId))
        .map(FlightLoadingJob::plannedPrice)
        .anyMatch(planned -> TradeRouteMapper.auec(planned) == asked);
  }
}
