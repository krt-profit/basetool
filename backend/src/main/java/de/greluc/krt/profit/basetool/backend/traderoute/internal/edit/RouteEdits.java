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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.edit;

import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightDevice;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteAlternativesRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCandidatesRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteOptimiseRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteReplanRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ResolvedRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteFingerprint;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ShipGrids;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobBudget;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteTask;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteWork;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * Starts the edit steps of a route, each a job of its own on current data (REQ-TRADE-044,
 * REQ-TRADE-050).
 */
@Service
@RequiredArgsConstructor
public class RouteEdits {

  private final JobBudget budget;
  private final EditPreparation preparation;
  private final RouteEditComputation computation;
  private final FlightResultWriter writer;
  private final RouteJobs jobs;

  /**
   * Plans the cargo of given stops.
   *
   * @param request the edit
   * @param owner who asks
   * @param device the kind of device a flight is edited on, or {@code null} without one
   * @return the job
   * @throws TradeRouteProblemException when the member's budget is used up, the edit does not fit
   *     its base or the current data, or the fast lane has no room
   */
  @NotNull
  public RouteJob replan(
      @NotNull RouteReplanRequest request, @NotNull JobOwner owner, @Nullable FlightDevice device) {
    budget.spend(owner.memberId());
    PreparedEdit edit = preparation.replan(request, owner).on(device);
    return startFlown(
        RouteJobKind.REPLAN, edit, owner, (_, stopped) -> computation.replan(edit, stopped));
  }

  /**
   * Searches better stops around the pinned ones. It replaces the member's older search on the same
   * channel.
   *
   * @param request the edit
   * @param owner who asks
   * @param device the kind of device a flight is edited on, or {@code null} without one
   * @return the job
   * @throws TradeRouteProblemException as for a new cargo plan, and when the route has more stops
   *     than a search plans or the search lane has no room
   */
  @NotNull
  public RouteJob optimise(
      @NotNull RouteOptimiseRequest request,
      @NotNull JobOwner owner,
      @Nullable FlightDevice device) {
    budget.spend(owner.memberId());
    return search(preparation.optimise(request, owner).on(device), owner);
  }

  /**
   * Searches better stops around some of a stored route's. It replaces the member's older search on
   * the same channel.
   *
   * @param request the request to search with
   * @param stored the stored route
   * @param pinned the terminals of the route that keep their position
   * @param owner who asks
   * @param grids the current grids by entry, counted from zero
   * @return the job
   * @throws TradeRouteProblemException when the member's budget is used up, the request does not
   *     fit the current data, the route has more stops than a search plans or the search lane has
   *     no room
   */
  @NotNull
  public RouteJob optimise(
      @NotNull RouteRequest request,
      @NotNull TradeRoute stored,
      @NotNull Set<UUID> pinned,
      @NotNull JobOwner owner,
      @NotNull Map<Integer, ShipGrids> grids) {
    budget.spend(owner.memberId());
    return search(preparation.optimise(request, stored, pinned, owner, grids), owner);
  }

  @NotNull
  private RouteJob search(@NotNull PreparedEdit edit, @NotNull JobOwner owner) {
    return startFlown(
        RouteJobKind.OPTIMISE,
        edit,
        owner,
        (improved, stopped) -> computation.optimise(edit, improved, stopped));
  }

  /**
   * Finds the best terminals for a further stop.
   *
   * @param request the edit
   * @param owner who asks
   * @return the job
   * @throws TradeRouteProblemException as for a new cargo plan
   */
  @NotNull
  public RouteJob candidates(@NotNull RouteCandidatesRequest request, @NotNull JobOwner owner) {
    budget.spend(owner.memberId());
    PreparedEdit edit = preparation.candidates(request, owner);
    return start(
        RouteJobKind.CANDIDATES,
        edit,
        owner,
        (_, stopped) -> computation.candidates(edit, stopped));
  }

  /**
   * Finds what else a stop can load.
   *
   * @param request the edit
   * @param owner who asks
   * @return the job
   * @throws TradeRouteProblemException as for a new cargo plan
   */
  @NotNull
  public RouteJob alternatives(@NotNull RouteAlternativesRequest request, @NotNull JobOwner owner) {
    budget.spend(owner.memberId());
    PreparedEdit edit = preparation.alternatives(request, owner);
    return start(
        RouteJobKind.ALTERNATIVES,
        edit,
        owner,
        (_, stopped) -> computation.alternatives(edit, stopped));
  }

  /** Starts an edit whose result becomes the route of its flight, if it has one. */
  @NotNull
  private RouteJob startFlown(
      @NotNull RouteJobKind kind,
      @NotNull PreparedEdit edit,
      @NotNull JobOwner owner,
      @NotNull RouteWork work) {
    FlightEdit flight = edit.flight();
    String target = flight == null ? null : writer.targetOf(flight.base(), kind);
    return jobs.start(taskOf(kind, edit, edit.fingerprint(), work).withTarget(target), owner);
  }

  @NotNull
  private RouteJob start(
      @NotNull RouteJobKind kind,
      @NotNull PreparedEdit edit,
      @NotNull JobOwner owner,
      @NotNull RouteWork work) {
    return jobs.start(taskOf(kind, edit, edit.fingerprint(), work), owner);
  }

  /**
   * Describes an edit's computation as a job.
   *
   * @param kind what it computes
   * @param edit the checked edit
   * @param inputs what its result depends on beside the request, a public record
   * @param work the computation
   * @return the task
   */
  @NotNull
  static RouteTask taskOf(
      @NotNull RouteJobKind kind,
      @NotNull PreparedEdit edit,
      @NotNull Record inputs,
      @NotNull RouteWork work) {
    ResolvedRequest request = edit.request();
    RouteTask task =
        new RouteTask(
                kind,
                request.query().maxStops(),
                RouteFingerprint.of(kind, request, 0, inputs).digest(),
                request.data().currentUntil(request.snapshot().offers().stream()),
                edit.shownRequest(),
                edit.shownShips(),
                request.vanished(),
                work)
            .withBasedOn(edit.basedOn());
    FlightEdit flight = edit.flight();
    return flight == null ? task : new RouteEcho(kind, flight.base().concealed()).of(task);
  }
}
