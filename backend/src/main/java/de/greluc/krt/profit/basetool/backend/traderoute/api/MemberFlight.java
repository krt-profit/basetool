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

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The route a member or the fleet of a mission flies (REQ-TRADE-133). Amounts are aUEC.
 *
 * @param id the flight
 * @param startId the id its start carried, or {@code null} when it carried none
 * @param startedFrom the computed route its start named, or {@code null} for a mission flight
 * @param sourceKind what it was started from
 * @param savedRouteId the saved route it was started from, or {@code null} for any other source
 * @param unitRouteId the unit route it was started from, or {@code null} for any other source
 * @param sourceName what the saved route was called at the start or the unit or mission route is
 *     called, or {@code null} for any other source and for a unit route that is gone or that the
 *     caller may not read
 * @param startedAt when it started
 * @param lastWriteAt when somebody last changed it
 * @param lastClient the exchange client behind that change, or {@code null} for the web
 * @param lastDevice the kind of device behind that change in the web, or {@code null} for an
 *     exchange client, a mission flight and a page that named none
 * @param step twice the position of the stop, counted from zero, and one more on the leg after it
 * @param stepCounter the counter of its steps on and back, which nothing else moves
 * @param routeCounter the counter of its stops, plan and marks
 * @param request the request of the route
 * @param ships what the route counts with for each ship, frozen at the start
 * @param route the whole route: what is done as it was, the rest as planned
 * @param dataVersion the data the rest was planned on
 * @param pricesChanged whether newer data waits for a click
 * @param loadingJobs the loading jobs in flying order
 * @param shipStates how each ship stands, in the order of the ships
 * @param earned the margin of the ticked sales
 * @param planned the expected margin of the sales still to come
 * @param cautiousPlanned that margin with the safety margin on what is still to be traded
 * @param aboardValue what the cargo aboard cost
 * @param undoSteps how many edits can be undone
 * @param redoSteps how many undone edits can be repeated
 * @param change what the re-plan of this very write changed, or {@code null} without one
 * @param mission the mission it belongs to, or {@code null} for a member's own flight
 */
public record MemberFlight(
    @NotNull UUID id,
    @Nullable UUID startId,
    @Nullable FlightOrigin startedFrom,
    @NotNull FlightSourceKind sourceKind,
    @Nullable UUID savedRouteId,
    @Nullable UUID unitRouteId,
    @Nullable String sourceName,
    @NotNull Instant startedAt,
    @NotNull Instant lastWriteAt,
    @Nullable String lastClient,
    @Nullable FlightDevice lastDevice,
    int step,
    int stepCounter,
    long routeCounter,
    @NotNull RouteRequest request,
    @NotNull @Unmodifiable List<RouteJobShip> ships,
    @With @NotNull TradeRoute route,
    @NotNull String dataVersion,
    boolean pricesChanged,
    @NotNull @Unmodifiable List<FlightLoadingJob> loadingJobs,
    @NotNull @Unmodifiable List<FlightShip> shipStates,
    @NotNull BigDecimal earned,
    @NotNull BigDecimal planned,
    @NotNull BigDecimal cautiousPlanned,
    @NotNull BigDecimal aboardValue,
    int undoSteps,
    int redoSteps,
    @Nullable TradeRouteChange change,
    @Nullable MissionFlightPart mission) {

  /** Copies the lists. */
  public MemberFlight {
    ships = List.copyOf(ships);
    loadingJobs = List.copyOf(loadingJobs);
    shipStates = List.copyOf(shipStates);
  }
}
