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
import java.util.function.IntFunction;
import java.util.function.Predicate;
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
   * @param writer who marks
   * @param flightId the flight
   * @param request all marks
   * @return the flight
   * @throws TradeRouteProblemException when the member flies no such route or a new mark is at no
   *     open stop
   */
  @NotNull
  @Transactional
  public MemberFlight mark(
      @NotNull FlightWriter writer, @NotNull UUID flightId, @NotNull FlightMarksRequest request) {
    LoadedFlight loaded = locked(writer.owner(), flightId, request.routeCounter());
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
        flights.replacePlan(loaded, plan.withMarks(request.marks())),
        writer,
        new FlightEvent.MarksChanged(
            marksOf(request.marks(), mark -> !before.contains(mark), loaded.terminals()),
            marksOf(
                before,
                mark -> request.marks().stream().noneMatch(kept -> isSamePlace(kept, mark)),
                loaded.terminals())));
  }

  /**
   * Takes the last edit back; without one nothing changes.
   *
   * @param writer who asks
   * @param flightId the flight
   * @param routeCounter the counter the caller sees
   * @return the flight
   * @throws TradeRouteProblemException when the member flies no such route
   */
  @NotNull
  @Transactional
  public MemberFlight undo(
      @NotNull FlightWriter writer, @NotNull UUID flightId, long routeCounter) {
    return stepped(
        locked(writer.owner(), flightId, routeCounter),
        steps::undo,
        writer,
        FlightEvent.Undone::new);
  }

  /**
   * Repeats the last undone edit; without one nothing changes.
   *
   * @param writer who asks
   * @param flightId the flight
   * @param routeCounter the counter the caller sees
   * @return the flight
   * @throws TradeRouteProblemException when the member flies no such route
   */
  @NotNull
  @Transactional
  public MemberFlight redo(
      @NotNull FlightWriter writer, @NotNull UUID flightId, long routeCounter) {
    return stepped(
        locked(writer.owner(), flightId, routeCounter),
        steps::redo,
        writer,
        FlightEvent.Redone::new);
  }

  /**
   * Takes over what the hangar ships can do today and plans the rest anew. The edits before belong
   * to other ships and cannot be undone any more.
   *
   * @param writer who asks
   * @param flightId the flight
   * @param routeCounter the counter the caller sees
   * @return the flight with the difference the new plan made
   * @throws TradeRouteProblemException when the member flies no such route, a ship cannot fly it
   *     any more, or the cargo aboard does not fit
   */
  @NotNull
  @Transactional
  public MemberFlight takeShips(
      @NotNull FlightWriter writer, @NotNull UUID flightId, long routeCounter) {
    LoadedFlight loaded = locked(writer.owner(), flightId, routeCounter);
    Flight flight = loaded.flight();
    FlightShips.Taken today = ships.readToday(flight, writer.owner().memberId());
    requireRoom(loaded, today.ships());
    flight.setShips(today.ships());
    flight.setPlan(flight.getPlan().withRequest(today.request()));
    steps.clear(flight);
    TradeRouteResult result =
        replanning.replan(loaded.base(), writer.owner()).orElseThrow(FlightChanges::notPlannable);
    LoadedFlight replanned =
        flights.replacePlan(
            loaded,
            new FlightPlan(
                flight.getPlan().getRequest(),
                result.routes().getFirst(),
                result.dataVersion(),
                loaded.position().openStop()));
    flights.write(replanned, writer, new FlightEvent.Edited(null, replanned.terminals().size()));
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
    LoadedFlight loaded = flights.lock(flightId, owner);
    flights.requireCurrent(loaded.flight(), routeCounter);
    return loaded;
  }

  @NotNull
  private MemberFlight stepped(
      @NotNull LoadedFlight loaded,
      @NotNull Function<Flight, Optional<FlightPlan>> step,
      @NotNull FlightWriter writer,
      @NotNull IntFunction<FlightEvent> event) {
    return step.apply(loaded.flight())
        .map(plan ->
            written(
                flights.replacePlan(loaded, plan),
                writer,
                event.apply(LoadedFlight.terminalsOf(plan).size())))
        .orElseGet(() -> views.of(loaded, null));
  }

  @NotNull
  private static List<FlightEvent.MarksChanged.Mark> marksOf(
      @NotNull List<RouteMark> marks,
      @NotNull Predicate<RouteMark> wanted,
      @NotNull List<UUID> terminals) {
    return marks.stream()
        .filter(wanted)
        .map(mark -> {
          int stop = terminals.indexOf(mark.terminalId());
          return new FlightEvent.MarksChanged.Mark(
              stop < 0 ? null : (Integer) stop,
              mark.commodityId(),
              mark.side(),
              mark.remainingScu());
        })
        .toList();
  }

  private static boolean isSamePlace(@NotNull RouteMark one, @NotNull RouteMark other) {
    return one.terminalId().equals(other.terminalId())
        && one.commodityId().equals(other.commodityId())
        && one.side() == other.side();
  }

  @NotNull
  private MemberFlight written(
      @NotNull LoadedFlight loaded, @NotNull FlightWriter writer, @NotNull FlightEvent event) {
    flights.write(loaded, writer, event);
    return views.of(loaded, null);
  }

  @NotNull
  private static TradeRouteProblemException notPlannable() {
    return new TradeRouteProblemException(
        TradeRouteProblemCode.TRADE_ROUTE_BASE_NOT_USABLE, "error.traderoute.flight.notPlannable");
  }
}
