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

import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The one personal flight a member has on every channel, and the flights that ended (REQ-TRADE-133,
 * REQ-TRADE-150). A stale counter or version is an optimistic-lock failure.
 */
public interface MemberFlights {

  /**
   * Reads the running flight.
   *
   * @param memberId the member
   * @return the flight
   * @throws TradeRouteProblemException when the member flies no route
   */
  @NotNull
  FlightView read(@NotNull UUID memberId);

  /**
   * Reads the running flight for a write and keeps it from changing until the transaction of the
   * caller ends. The write must read nothing of it before.
   *
   * @param memberId the member
   * @return the flight
   * @throws TradeRouteProblemException when the member flies no route
   */
  @NotNull
  FlightView lock(@NotNull UUID memberId);

  /**
   * Finds the flight a request with this start id started (REQ-TRADE-135). No other start of the
   * member goes on until the transaction ends.
   *
   * @param memberId the member
   * @param startId the start id
   * @return the running flight, or empty when no request with that id landed
   * @throws TradeRouteProblemException when the flight with that start id has ended
   */
  @NotNull
  Optional<FlightView> landed(@NotNull UUID memberId, @NotNull UUID startId);

  /**
   * Starts a flight on a computed route. A running flight is never replaced.
   *
   * @param memberId the member
   * @param channel the channel the job was started through
   * @param startId the id the caller made for this start
   * @param jobId the job
   * @param routeIndex the route's place in its result, counted from zero
   * @return the flight with that start id
   * @throws TradeRouteProblemException when the job has no such route or a flight runs
   */
  @NotNull
  FlightView start(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull UUID startId,
      @NotNull UUID jobId,
      int routeIndex);

  /**
   * Moves the convoy one step; a step already taken changes nothing.
   *
   * @param memberId the member
   * @param channel the channel the write comes through
   * @param flightId the flight the caller sees
   * @param step the step
   * @return the flight
   * @throws TradeRouteProblemException when the member flies no such route or the step is none
   */
  @NotNull
  FlightView step(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull UUID flightId,
      @NotNull @Valid FlightStepRequest step);

  /**
   * Ticks or unticks a loading job of the running flight.
   *
   * @param memberId the member
   * @param channel the channel the write comes through
   * @param flightId the flight the caller sees
   * @param loadingId the loading job
   * @param tick what was traded
   * @return the flight with the difference a new plan of the rest made
   * @throws TradeRouteProblemException when the member's flight has no such loading job, the convoy
   *     is not at its stop, or the ship cannot trade that much
   */
  @NotNull
  FlightView tick(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull UUID flightId,
      @NotNull UUID loadingId,
      @NotNull @Valid FlightTickRequest tick);

  /**
   * Replaces the marks of the flight.
   *
   * @param memberId the member
   * @param channel the channel the write comes through
   * @param flightId the flight the caller sees
   * @param marks every mark and the route counter
   * @return the flight
   * @throws TradeRouteProblemException when the member flies no such route or a mark does not fit
   */
  @NotNull
  FlightView mark(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull UUID flightId,
      @NotNull @Valid FlightMarksRequest marks);

  /**
   * Takes back the last edit since the last tick.
   *
   * @param memberId the member
   * @param channel the channel the write comes through
   * @param flightId the flight the caller sees
   * @param routeCounter the counter of its route
   * @return the flight
   * @throws TradeRouteProblemException when the member flies no such route
   */
  @NotNull
  FlightView undo(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull UUID flightId,
      long routeCounter);

  /**
   * Repeats the last edit that was taken back.
   *
   * @param memberId the member
   * @param channel the channel the write comes through
   * @param flightId the flight the caller sees
   * @param routeCounter the counter of its route
   * @return the flight
   * @throws TradeRouteProblemException when the member flies no such route
   */
  @NotNull
  FlightView redo(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull UUID flightId,
      long routeCounter);

  /**
   * Completes the flight at its last stop.
   *
   * @param memberId the member
   * @param channel the channel the write comes through
   * @param flightId the flight the caller sees
   * @param routeCounter the counter of its route
   * @return the entry of the history
   * @throws TradeRouteProblemException when the member flies no such route or the convoy is not at
   *     the last stop
   */
  @NotNull
  UUID finish(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull UUID flightId,
      long routeCounter);

  /**
   * Gives the flight up.
   *
   * @param memberId the member
   * @param channel the channel the write comes through
   * @param flightId the flight the caller sees
   * @param routeCounter the counter of its route
   * @return the entry of the history
   * @throws TradeRouteProblemException when the member flies no such route
   */
  @NotNull
  UUID abandon(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull UUID flightId,
      long routeCounter);

  /**
   * Lists the ended flights.
   *
   * @param memberId the member
   * @return the flights, the last ended first
   */
  @NotNull
  @Unmodifiable
  List<EndedFlightView> history(@NotNull UUID memberId);

  /**
   * Reads an ended flight.
   *
   * @param memberId the member
   * @param entryId the entry of the history
   * @return the flight
   * @throws NotFoundException when the member has no such entry
   */
  @NotNull
  EndedFlightView ended(@NotNull UUID memberId, @NotNull UUID entryId);

  /**
   * Deletes an ended flight for good.
   *
   * @param memberId the member
   * @param entryId the entry of the history
   * @throws NotFoundException when the member has no such entry
   */
  void deleteEnded(@NotNull UUID memberId, @NotNull UUID entryId);
}
