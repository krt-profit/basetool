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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ConcealedDrives;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.EditedFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightBase;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlownRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlownTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Hands the running flights to the edit jobs and takes their results (REQ-TRADE-145). */
@Service
@RequiredArgsConstructor
class FlightRouteWrites implements FlightRoutes {

  private final RunningFlights flights;
  private final FlightRepository repository;
  private final EditSteps steps;
  private final FlightMetrics metrics;
  private final MissionFlightDesk missions;

  @Override
  @Transactional
  public @NotNull FlightBase read(@NotNull RouteBase base, @NotNull JobOwner owner) {
    LoadedFlight loaded = flights.lock(Objects.requireNonNull(base.flightId()), owner);
    flights.requireCurrent(loaded.flight(), Objects.requireNonNull(base.routeCounter()));
    return loaded
        .base()
        .withByRole(!isStillFlown(loaded.flight(), owner))
        .withConcealed(concealedIn(loaded.flight()));
  }

  /** A member may fly for a mission without belonging to the circle that sees its loadouts. */
  @NotNull
  private ConcealedDrives concealedIn(@NotNull Flight flight) {
    ConcealedDrives drives = flight.loadoutDrives();
    return drives.equals(ConcealedDrives.NONE)
        ? drives
        : missions
            .seatOf(flight.flownRouteId(), flight.getFleet(), flight.getShips(), drives)
            .concealed();
  }

  @Override
  @Transactional
  public @NotNull Optional<TradeRouteResult> apply(
      @NotNull EditedFlight edited,
      @NotNull JobOwner owner,
      @NotNull RouteRequest request,
      @NotNull TradeRouteResult result,
      @NotNull BooleanSupplier wanted) {
    if (result.routes().isEmpty()) {
      return Optional.of(result);
    }
    LoadedFlight now =
        repository
            .lockOwnOrMission(edited.flightId(), owner.memberId())
            .filter(flight -> edited.byRole() || isStillFlown(flight, owner))
            .map(flights::loaded)
            .orElse(null);
    if (!wanted.getAsBoolean()) {
      return Optional.empty();
    }
    TradeRoute route = result.routes().getFirst();
    if (now == null || !isUntouched(now, edited, route)) {
      metrics.conflict(FlightMetrics.Part.ROUTE);
      return Optional.of(
          TradeRouteResult.refused(
              result.dataVersion(),
              result.dataAt(),
              TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_CHANGED));
    }
    steps.keep(now.flight());
    FlightPlan plan =
        new FlightPlan(
            request.withShips(now.flight().getPlan().getRequest().ships()),
            route,
            result.dataVersion(),
            edited.openStop());
    flights.write(
        flights.replacePlan(now, plan),
        new FlightWriter(owner, edited.device()),
        new FlightEvent.Edited(edited.block(), route.stops().size()));
    return Optional.of(result);
  }

  /** Whether the member flies it without the help of a role; a job runs outside any request. */
  private boolean isStillFlown(@NotNull Flight flight, @NotNull JobOwner owner) {
    return !flight.isOfMission()
        || missions.flies(flight.flownRouteId(), flight.getFleet(), owner.memberId());
  }

  /**
   * Whether nothing the edited route changes was changed since the edit read the flight. The convoy
   * may be further on, but not back at a stop the edit took as done.
   */
  private static boolean isUntouched(
      @NotNull LoadedFlight now, @NotNull EditedFlight edited, @NotNull TradeRoute route) {
    List<UUID> terminals = route.stops().stream().map(TradeRouteStop::terminalId).toList();
    if (now.flight().getRouteCounter() != edited.routeCounter()
        || now.position().openStop() < edited.openStop()
        || !now.agreesUpToHere(terminals)) {
      return false;
    }
    Map<FlownTrade.Key, FlownTrade> before = byKey(edited.jobs());
    Map<FlownTrade.Key, FlownTrade> after = byKey(now.state().jobs());
    Map<FlownTrade.Key, FlownTrade> planned = byKey(FlownRoute.plannedJobs(route.stops()));
    return Stream.concat(before.keySet().stream(), after.keySet().stream())
        .distinct()
        .filter(key -> !Objects.equals(before.get(key), after.get(key)))
        .allMatch(key -> isPlannedAlike(after.get(key), planned.get(key)));
  }

  private static boolean isPlannedAlike(@Nullable FlownTrade current, @Nullable FlownTrade edited) {
    return current != null
        && edited != null
        && !current.isDeviating()
        && current.plannedScu() == edited.plannedScu()
        && current.plannedPrice() == edited.plannedPrice();
  }

  @NotNull
  private static Map<FlownTrade.Key, FlownTrade> byKey(@NotNull List<FlownTrade> jobs) {
    return jobs.stream().collect(Collectors.toMap(FlownTrade::key, Function.identity()));
  }
}
