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

import de.greluc.krt.profit.basetool.backend.traderoute.api.EndedFlightView;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightView;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadoutCounting;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlights;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberHoldings;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberSavedRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RoutePlanning;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.SavedRouteView;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/**
 * Hands out what the Basetool holds of a member's routes, and only what the client may read: every
 * loadout and every hangar ship in it (REQ-TXCH-002, REQ-LXCH-010). Nothing else of the family
 * reads a job, a saved route or a flight. Each refusal is {@code SCOPE_MISSING}.
 */
@Component
@RequiredArgsConstructor
class TradeRouteHoldings {

  private final RoutePlanning planning;
  private final MemberSavedRoutes savedRoutes;
  private final MemberFlights flights;
  private final TradeRouteLoadouts loadouts;
  private final ExchangeGate gate;

  /**
   * Reads a job of the client.
   *
   * @param jobId the job
   * @param caller the acting member and client
   * @param authentication the same caller with its capabilities
   * @return the job
   */
  @NotNull
  RouteJob job(
      @NotNull UUID jobId, @NotNull ExchangeCaller caller, @NotNull Authentication authentication) {
    return requireReadableJob(
        planning.read(caller.member(), TradeRouteChannel.of(caller), jobId), authentication);
  }

  /**
   * Refuses a job the client may not read.
   *
   * @param job the job
   * @param authentication the caller with its capabilities
   * @return the same job
   */
  @NotNull
  RouteJob requireReadableJob(@NotNull RouteJob job, @NotNull Authentication authentication) {
    requireFigures(job.holdings(), authentication);
    return job;
  }

  /**
   * Refuses figures that come from something of the member the client may not read.
   *
   * @param held what counts in them
   * @param authentication the caller with its capabilities
   */
  void requireFigures(@NotNull MemberHoldings held, @NotNull Authentication authentication) {
    loadouts.of(authentication).requireShowable(held);
    requireShips(held, authentication);
  }

  /**
   * Reads what a route of one of the client's jobs was computed for. A job the client may not read
   * is refused before anything else is told of it.
   *
   * @param base the job's route
   * @param caller the acting member and client
   * @param authentication the same caller with its capabilities
   * @return its working request
   */
  @NotNull
  RouteRequest requestOf(
      @NotNull RouteBase base,
      @NotNull ExchangeCaller caller,
      @NotNull Authentication authentication) {
    if (base.jobId() != null) {
      RouteJob _ = job(base.jobId(), caller, authentication);
    }
    return planning.requestOf(caller.member(), TradeRouteChannel.of(caller), base);
  }

  /**
   * Reads a saved route.
   *
   * @param routeId the route
   * @param caller the acting member and client
   * @param authentication the same caller with its capabilities
   * @return the route
   */
  @NotNull
  SavedRouteView saved(
      @NotNull UUID routeId,
      @NotNull ExchangeCaller caller,
      @NotNull Authentication authentication) {
    return requireReadableRoute(
        TradeRouteLookups.saved(() -> savedRoutes.read(caller.member(), routeId)), authentication);
  }

  /**
   * Locks a saved route, so that what the client may read of it holds until its write is committed.
   *
   * @param routeId the route
   * @param caller the acting member and client
   * @param authentication the same caller with its capabilities
   */
  void lockSaved(
      @NotNull UUID routeId,
      @NotNull ExchangeCaller caller,
      @NotNull Authentication authentication) {
    SavedRouteView _ =
        requireReadableRoute(
            TradeRouteLookups.saved(() -> savedRoutes.lock(caller.member(), routeId)),
            authentication);
  }

  /**
   * Lists the saved routes.
   *
   * @param caller the acting member and client
   * @param authentication the same caller with its capabilities
   * @return the routes, each with whether the client may read more than its stops
   */
  @NotNull
  @Unmodifiable
  List<Listed<SavedRouteView>> savedRoutes(
      @NotNull ExchangeCaller caller, @NotNull Authentication authentication) {
    boolean hangar = readsHangar(authentication);
    return listed(
        savedRoutes.list(caller.member()),
        loadouts.of(authentication),
        route -> hangar || !MemberHoldings.of(route.request(), route.ships()).hangarShip());
  }

  /**
   * Reads the running flight.
   *
   * @param caller the acting member and client
   * @param authentication the same caller with its capabilities
   * @return the flight
   */
  @NotNull
  FlightView flight(@NotNull ExchangeCaller caller, @NotNull Authentication authentication) {
    return requireReadableFlight(flights.read(caller.member()), authentication);
  }

  /**
   * Locks the running flight before a write reads anything of it, so that writes of two devices
   * follow each other.
   *
   * @param caller the acting member and client
   * @param authentication the same caller with its capabilities
   * @return the flight
   */
  @NotNull
  FlightView lockFlight(@NotNull ExchangeCaller caller, @NotNull Authentication authentication) {
    return requireReadableFlight(flights.lock(caller.member()), authentication);
  }

  /**
   * Refuses a flight the client may not read.
   *
   * @param view the flight
   * @param authentication the caller with its capabilities
   * @return the same flight
   */
  @NotNull
  FlightView requireReadableFlight(
      @NotNull FlightView view, @NotNull Authentication authentication) {
    return requireReadable(view, view.flight().request(), view.flight().ships(), authentication);
  }

  /**
   * Reads an ended flight.
   *
   * @param entryId the entry of the history
   * @param caller the acting member and client
   * @param authentication the same caller with its capabilities
   * @return the flight
   */
  @NotNull
  EndedFlightView ended(
      @NotNull UUID entryId,
      @NotNull ExchangeCaller caller,
      @NotNull Authentication authentication) {
    EndedFlightView ended = TradeRouteLookups.flight(() -> flights.ended(caller.member(), entryId));
    return requireReadable(ended, ended.flight().request(), ended.flight().ships(), authentication);
  }

  /**
   * Lists the ended flights.
   *
   * @param caller the acting member and client
   * @param authentication the same caller with its capabilities
   * @return the flights, each with whether the client may read more than its stops
   */
  @NotNull
  @Unmodifiable
  List<Listed<EndedFlightView>> endedFlights(
      @NotNull ExchangeCaller caller, @NotNull Authentication authentication) {
    boolean hangar = readsHangar(authentication);
    return listed(
        flights.history(caller.member()),
        loadouts.of(authentication),
        ended ->
            hangar
                || !MemberHoldings.of(ended.flight().request(), ended.flight().ships())
                    .hangarShip());
  }

  @NotNull
  private SavedRouteView requireReadableRoute(
      @NotNull SavedRouteView route, @NotNull Authentication authentication) {
    return requireReadable(route, route.request(), route.ships(), authentication);
  }

  @NotNull
  private <T extends LoadoutCounting> T requireReadable(
      @NotNull T held,
      @NotNull RouteRequest request,
      @NotNull List<RouteJobShip> ships,
      @NotNull Authentication authentication) {
    loadouts.of(authentication).requireShowable(held);
    requireShips(MemberHoldings.of(request, ships), authentication);
    return held;
  }

  private void requireShips(@NotNull MemberHoldings held, @NotNull Authentication authentication) {
    if (held.hangarShip()) {
      gate.requireFurther(ExchangeCapability.HANGAR_READ, authentication);
    }
  }

  private boolean readsHangar(@NotNull Authentication authentication) {
    return gate.holds(ExchangeCapability.HANGAR_READ, authentication);
  }

  @NotNull
  @Unmodifiable
  private <T extends LoadoutCounting> List<Listed<T>> listed(
      @NotNull List<T> held,
      @NotNull TradeRouteLoadoutAccess access,
      @NotNull Predicate<T> shipsReadable) {
    return held.stream()
        .map(one -> new Listed<>(one, access.isShowable(one) && shipsReadable.test(one)))
        .toList();
  }

  /**
   * An entry of a list.
   *
   * @param held the saved route or flight
   * @param readable whether the client may read its figures and content
   * @param <T> what it is
   */
  record Listed<T>(@NotNull T held, boolean readable) {}
}
