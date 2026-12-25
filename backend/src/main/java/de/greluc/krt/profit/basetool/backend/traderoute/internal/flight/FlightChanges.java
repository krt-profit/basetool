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

import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightMarksRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteMark;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.FlightReplanning;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.ShipAccount;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Changes the route of a flight without an edit job (REQ-TRADE-133, REQ-TRADE-141, REQ-TRADE-147).
 * Every call names the route counter it is based on; a stale one is a conflict.
 */
@Service
@RequiredArgsConstructor
public class FlightChanges {

  private final RunningFlights flights;
  private final EditSteps steps;
  private final FlightShips ships;
  private final FlightReplanning replanning;
  private final FlightViews views;

  /**
   * Shows the route a member flies.
   *
   * @param memberId the member
   * @return the flight
   * @throws TradeRouteProblemException when the member flies no route
   */
  @NotNull
  @Transactional(readOnly = true)
  public MemberFlight show(@NotNull UUID memberId) {
    return views.of(flights.current(memberId), null);
  }

  /**
   * Shows the route a member flies to a write that reads it first; nothing else changes it until
   * the transaction ends.
   *
   * @param memberId the member
   * @return the flight
   * @throws TradeRouteProblemException when the member flies no route
   */
  @NotNull
  @Transactional(propagation = Propagation.MANDATORY)
  public MemberFlight lock(@NotNull UUID memberId) {
    return views.of(flights.lockCurrent(memberId), null);
  }

  /**
   * Replaces the marks; the plan stays until the member asks for another one.
   *
   * @param owner who marks
   * @param flightId the flight
   * @param request all marks
   * @return the flight
   * @throws TradeRouteProblemException when the member flies no such route or a new mark is at no
   *     open stop
   */
  @NotNull
  @Transactional
  public MemberFlight mark(
      @NotNull JobOwner owner, @NotNull UUID flightId, @NotNull FlightMarksRequest request) {
    LoadedFlight loaded = locked(owner, flightId, request.routeCounter());
    FlightPlan plan = loaded.flight().getPlan();
    List<RouteMark> before = plan.getRoute().marks();
    int openStop = loaded.position().openStop();
    List<UUID> open = loaded.terminals().subList(openStop, loaded.terminals().size());
    if (!request.marks().stream()
        .allMatch(mark -> before.contains(mark) || open.contains(mark.terminalId()))) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTE_MARK_INVALID, "error.traderoute.edit.mark");
    }
    if (before.equals(request.marks())) {
      return views.of(loaded, null);
    }
    steps.keep(loaded.flight());
    return written(
        flights.replacePlan(
            loaded,
            new FlightPlan(
                plan.getRequest(),
                plan.getRoute().withMarks(request.marks()),
                plan.getDataVersion())),
        owner);
  }

  /**
   * Takes the last edit back; without one nothing changes.
   *
   * @param owner who asks
   * @param flightId the flight
   * @param routeCounter the counter the caller sees
   * @return the flight
   * @throws TradeRouteProblemException when the member flies no such route
   */
  @NotNull
  @Transactional
  public MemberFlight undo(@NotNull JobOwner owner, @NotNull UUID flightId, long routeCounter) {
    return stepped(locked(owner, flightId, routeCounter), steps::undo, owner);
  }

  /**
   * Repeats the last undone edit; without one nothing changes.
   *
   * @param owner who asks
   * @param flightId the flight
   * @param routeCounter the counter the caller sees
   * @return the flight
   * @throws TradeRouteProblemException when the member flies no such route
   */
  @NotNull
  @Transactional
  public MemberFlight redo(@NotNull JobOwner owner, @NotNull UUID flightId, long routeCounter) {
    return stepped(locked(owner, flightId, routeCounter), steps::redo, owner);
  }

  /**
   * Takes over what the hangar ships can do today and plans the rest anew. The edits before belong
   * to other ships and cannot be undone any more.
   *
   * @param owner who asks
   * @param flightId the flight
   * @param routeCounter the counter the caller sees
   * @return the flight with the difference the new plan made
   * @throws TradeRouteProblemException when the member flies no such route, a ship cannot fly it
   *     any more, or the cargo aboard does not fit
   */
  @NotNull
  @Transactional
  public MemberFlight takeShips(
      @NotNull JobOwner owner, @NotNull UUID flightId, long routeCounter) {
    LoadedFlight loaded = locked(owner, flightId, routeCounter);
    Flight flight = loaded.flight();
    List<RouteJobShip> today = ships.readToday(flight);
    requireRoom(loaded, today);
    flight.setShips(today);
    steps.clear(flight);
    TradeRouteResult result =
        replanning.replan(loaded.base(), owner).orElseThrow(FlightChanges::notPlannable);
    LoadedFlight replanned =
        flights.replacePlan(
            loaded,
            new FlightPlan(
                flight.getPlan().getRequest(), result.routes().getFirst(), result.dataVersion()));
    flights.write(replanned, owner);
    return views.of(replanned, result.routes().getFirst().change());
  }

  private static void requireRoom(@NotNull LoadedFlight loaded, @NotNull List<RouteJobShip> today) {
    List<ShipAccount> accounts = loaded.state().done().ships();
    for (int ship = 0; ship < today.size(); ship++) {
      int aboard =
          accounts.get(ship).aboard().values().stream().mapToInt(ShipAccount.Stock::scu).sum();
      if (aboard > today.get(ship).values().scu()) {
        throw new TradeRouteProblemException(
            TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_CARGO_ABOARD,
            "error.traderoute.flight.cargoAboard");
      }
    }
  }

  @NotNull
  private LoadedFlight locked(@NotNull JobOwner owner, @NotNull UUID flightId, long routeCounter) {
    LoadedFlight loaded = flights.lock(flightId, owner.memberId());
    flights.requireCurrent(loaded.flight(), routeCounter);
    return loaded;
  }

  @NotNull
  private MemberFlight stepped(
      @NotNull LoadedFlight loaded,
      @NotNull Function<Flight, Optional<FlightPlan>> step,
      @NotNull JobOwner owner) {
    return step.apply(loaded.flight())
        .map(plan -> written(flights.replacePlan(loaded, plan), owner))
        .orElseGet(() -> views.of(loaded, null));
  }

  @NotNull
  private MemberFlight written(@NotNull LoadedFlight loaded, @NotNull JobOwner owner) {
    flights.write(loaded, owner);
    return views.of(loaded, null);
  }

  @NotNull
  private static TradeRouteProblemException notPlannable() {
    return new TradeRouteProblemException(
        TradeRouteProblemCode.TRADE_ROUTE_BASE_NOT_USABLE, "error.traderoute.flight.notPlannable");
  }
}
