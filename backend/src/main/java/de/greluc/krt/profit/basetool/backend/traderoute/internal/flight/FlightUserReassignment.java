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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flight;

import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRows;
import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRowsMover;
import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRowsReassignment;
import de.greluc.krt.profit.basetool.backend.platform.api.PreparedUserReassignmentParticipant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lets the flights follow the member through an account merge (REQ-SEC-046). A member flies one
 * route, so when both accounts do, the flight of the emptied one ends and moves with its history,
 * of which the surviving account keeps as many flights as any member.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
class FlightUserReassignment extends OwnedRowsReassignment
    implements PreparedUserReassignmentParticipant {

  private static final int POSITION = 260;

  private final FlightRepository repository;
  private final EndedFlightRepository history;
  private final RunningFlights flights;
  private final FlightEnding ending;
  private final FlightLocks locks;

  /**
   * Declares the columns.
   *
   * @param mover the engine that runs the statements
   * @param repository the running flights
   * @param history the ended flights
   * @param flights loads them
   * @param ending ends them
   * @param locks locks them before the account rows
   */
  FlightUserReassignment(
      @NotNull OwnedRowsMover mover,
      @NotNull FlightRepository repository,
      @NotNull EndedFlightRepository history,
      @NotNull RunningFlights flights,
      @NotNull FlightEnding ending,
      @NotNull FlightLocks locks) {
    super(
        mover,
        POSITION,
        List.of(
            OwnedRows.of("trade_route_flight", "user_id"),
            OwnedRows.of("trade_route_flight_history", "user_id"),
            OwnedRows.of("trade_route_flight_loading", "ticked_by")),
        List.of());
    this.repository = repository;
    this.history = history;
    this.flights = flights;
    this.ending = ending;
    this.locks = locks;
  }

  @Override
  public void prepareMerge(@NotNull UUID source, @NotNull UUID target) {
    locks.forMembers(source, target);
  }

  @Override
  public @NotNull List<Moved> reassign(@NotNull UUID source, @NotNull UUID target) {
    if (repository.countByUserId(target) > 0) {
      repository
          .lockByUserId(source)
          .ifPresent(flight -> ending.end(flights.loaded(flight), FlightEnd.ABANDONED, null));
    }
    history.clearSharedStarts(source, target);
    List<Moved> moved = super.reassign(source, target);
    history.deleteBeyond(target, FlightEnding.MOST_KEPT);
    return moved;
  }
}
