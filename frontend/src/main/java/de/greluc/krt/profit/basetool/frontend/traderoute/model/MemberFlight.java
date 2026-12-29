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

package de.greluc.krt.profit.basetool.frontend.traderoute.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.BackendEnumAsString;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code MemberFlight}: the route a member flies, as every channel
 * shows it (REQ-TRADE-133). Amounts are aUEC.
 *
 * @param id the flight
 * @param startId the id its start named, or {@code null} for a flight without one
 * @param startedFrom the job's route it was started on, or {@code null} for a mission flight
 * @param sourceKind what it was started from
 * @param savedRouteId the saved route it was started from, or {@code null} for any other source
 * @param unitRouteId the unit route it was started from, or {@code null}
 * @param sourceName what that saved or unit route was called at the start, or {@code null}
 * @param startedAt when it started
 * @param lastWriteAt when somebody last changed it
 * @param lastClient the exchange client behind that change, or {@code null} for the web
 * @param lastDevice the kind of device behind that change in the web, or {@code null} when unknown
 * @param step twice the position of the stop, counted from zero, and one more on the leg after it
 * @param stepCounter how many steps on and back it has taken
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
@DtoMirror
public record MemberFlight(
    UUID id,
    UUID startId,
    FlightOrigin startedFrom,
    @BackendEnumAsString String sourceKind,
    UUID savedRouteId,
    UUID unitRouteId,
    String sourceName,
    Instant startedAt,
    Instant lastWriteAt,
    String lastClient,
    @BackendEnumAsString String lastDevice,
    int step,
    int stepCounter,
    long routeCounter,
    RouteRequest request,
    List<RouteJobShip> ships,
    TradeRoute route,
    String dataVersion,
    boolean pricesChanged,
    List<FlightLoadingJob> loadingJobs,
    List<FlightShip> shipStates,
    BigDecimal earned,
    BigDecimal planned,
    BigDecimal cautiousPlanned,
    BigDecimal aboardValue,
    int undoSteps,
    int redoSteps,
    TradeRouteChange change,
    MissionFlightPart mission) {}
