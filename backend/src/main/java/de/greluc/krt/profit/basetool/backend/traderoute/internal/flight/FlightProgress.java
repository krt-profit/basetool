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

import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightStepRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightTickRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteChange;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteDescriber;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.FlightReplanning;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.ConvoyPosition;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlownTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Moves a flight on and records what was traded (REQ-TRADE-138 to REQ-TRADE-140). */
@Service
@RequiredArgsConstructor
public class FlightProgress {

  private final RunningFlights flights;
  private final EditSteps steps;
  private final EarlierPlanRepository plans;
  private final FlightReplanning replanning;
  private final FlightMetrics metrics;
  private final FlightViews views;
  private final MissionFlightDesk missions;
  private final FlownPrices prices;

  /**
   * Moves the convoy one step. A step that is taken already answers as done. When the convoy leaves
   * a stop, the prices members met there other than planned go to the shared price ranges.
   *
   * @param writer who moves it
   * @param flightId the flight
   * @param request the step it is at, the one to take and the counter of the steps
   * @return the flight
   * @throws ObjectOptimisticLockingFailureException when the convoy is at another step or moved
   *     since the caller saw it
   * @throws TradeRouteProblemException when the member flies no such route or the step does not
   *     follow
   */
  @NotNull
  @Transactional
  public MemberFlight step(
      @NotNull FlightWriter writer, @NotNull UUID flightId, @NotNull FlightStepRequest request) {
    LoadedFlight loaded = flights.lock(flightId, writer.owner());
    Flight flight = loaded.flight();
    int from = flight.getPositionStep();
    int to = request.toStep();
    if (to == from) {
      return views.of(loaded, null);
    }
    if (request.fromStep() != from || request.stepCounter() != flight.getStepCounter()) {
      metrics.conflict(FlightMetrics.Part.POSITION);
      throw new ObjectOptimisticLockingFailureException(Flight.class, flightId);
    }
    final ConvoyPosition left = loaded.position();
    ConvoyPosition target = new ConvoyPosition(to);
    boolean on = to == from + 1 && target.openStop() < loaded.terminals().size();
    boolean back = to == from - 1 && loaded.position().isOnLeg();
    if (!on && !back) {
      throw invalidPosition();
    }
    flight.setPositionStep(to);
    flight.setStepCounter(flight.getStepCounter() + 1);
    if (on) {
      steps.dropOutrun(loaded);
    }
    flights.write(loaded, writer, new FlightEvent.Stepped(from, to));
    if (on && !left.isOnLeg()) {
      prices.contribute(loaded, left.stop());
    }
    return views.of(loaded, null);
  }

  /**
   * Ticks or unticks a loading job at the stop the convoy is at. A quantity or price other than
   * planned plans the rest anew, and so does a tick at a stop the route does not plan any more
   * because the convoy went back; unticking takes that back, or plans the rest once more when
   * another job changed since.
   *
   * @param writer who ticks it
   * @param flightId the flight
   * @param loadingId the loading job
   * @param request what was traded and the version of the job the caller sees
   * @return the flight with the difference a new plan of the rest made
   * @throws ObjectOptimisticLockingFailureException when the version is stale
   * @throws AccessDeniedException when the member left the fleet of a mission flight meanwhile
   * @throws TradeRouteProblemException when the member flies no such route, the convoy is not at
   *     the job's stop, the ship cannot trade that much, or the job budget is used up
   */
  @NotNull
  @Transactional
  public MemberFlight tick(
      @NotNull FlightWriter writer,
      @NotNull UUID flightId,
      @NotNull UUID loadingId,
      @NotNull FlightTickRequest request) {
    JobOwner owner = writer.owner();
    LoadedFlight loaded = flights.lock(flightId, owner);
    FlightLoading loading = Entities.require(loaded.loading(loadingId), "Loading job not found");
    requireCurrent(loading, request.version());
    if (loaded.position().isOnLeg() || loading.getStopIndex() != loaded.position().stop()) {
      throw invalidPosition();
    }
    FlownTrade.Actual actual = request.ticked() ? actualOf(request, loading.job()) : null;
    if (Objects.equals(actual, loading.job().actual())) {
      return views.of(loaded, null);
    }
    final boolean aboard = isAboard(loaded.flight(), owner);
    final boolean stale = loading.job().isDeviating() && !isUntickable(loaded, loadingId);
    plans.deleteByFlightIdAndLoadingIdNotNullAndLoadingIdNot(flightId, loadingId);
    LoadedFlight reverted = untick(loaded, loading);
    loading.setActual(actual, loaded.flight().isOfMission() ? owner.memberId() : null);
    FlightBounds.requireFits(reverted.state(), loading.key());
    if (request.ticked() || stale) {
      steps.clear(reverted.flight());
    }
    boolean replans =
        stale
            || loading.job().isDeviating()
            || (request.ticked() && isPlannedPast(reverted.flight().getPlan(), reverted));
    Replanned after =
        replans
            ? replan(reverted, actual == null ? null : loadingId, owner)
            : new Replanned(reverted, null);
    FlownTrade.Key key = loading.key();
    flights.write(
        after.flight(),
        writer,
        new FlightEvent.LoadingChanged(key.stop(), key.commodityId(), key.side(), actual));
    requireNotLeft(aboard, after.flight().flight(), owner);
    return views.of(after.flight(), after.change());
  }

  /**
   * Refuses a member who left the fleet while the write went on. Storing who ticked a job waits for
   * an account merge under way, and the merge hands the member's place to the other account.
   */
  private void requireNotLeft(boolean aboard, @NotNull Flight flight, @NotNull JobOwner owner) {
    if (aboard && !isAboard(flight, owner)) {
      throw new AccessDeniedException("Member left the fleet of flight " + flight.getId());
    }
  }

  private boolean isAboard(@NotNull Flight flight, @NotNull JobOwner owner) {
    return flight.isOfMission()
        && missions.flies(flight.flownRouteId(), flight.getFleet(), owner.memberId());
  }

  private void requireCurrent(@NotNull FlightLoading loading, long version) {
    if (!OptimisticLock.isCurrent(loading.getVersion(), version)) {
      metrics.conflict(FlightMetrics.Part.LOADING);
      OptimisticLock.checkRequired(
          loading.getVersion(), version, FlightLoading.class, loading.getId());
    }
  }

  /**
   * Whether the route before the job's tick can still come back, since nothing replaced it and it
   * plans the stop.
   */
  private boolean isUntickable(@NotNull LoadedFlight loaded, @NotNull UUID loadingId) {
    return plans
        .findByLoadingId(loadingId)
        .filter(before -> before.getRouteCounter() == loaded.flight().getRouteCounter())
        .filter(before -> !isPlannedPast(before.getPlan(), loaded))
        .isPresent();
  }

  /** Whether a route takes the stop the convoy is at as done. */
  private static boolean isPlannedPast(@NotNull FlightPlan plan, @NotNull LoadedFlight loaded) {
    return plan.getPlannedFromStop() > loaded.position().openStop();
  }

  /** Unticks a job; the route before its tick comes back when nothing else changed it since. */
  @NotNull
  private LoadedFlight untick(@NotNull LoadedFlight loaded, @NotNull FlightLoading loading) {
    Optional<EarlierPlan> before = plans.findByLoadingId(loading.getId());
    boolean returns = isUntickable(loaded, loading.getId());
    loading.setActual(null, null);
    before.ifPresent(plan -> {
      plans.delete(plan);
      plans.flush();
    });
    return before
        .filter(_ -> returns)
        .map(plan -> flights.replacePlan(loaded, plan.getPlan()))
        .orElse(loaded);
  }

  /** Plans the rest anew; without today's data for it the rest stays as planned. */
  @NotNull
  private Replanned replan(
      @NotNull LoadedFlight loaded, @Nullable UUID tickedId, @NotNull JobOwner owner) {
    return replanning
        .replan(loaded.base(), owner)
        .map(result -> {
          Flight flight = loaded.flight();
          if (tickedId != null) {
            plans.save(EarlierPlan.beforeTick(flight, tickedId));
          }
          FlightPlan plan =
              new FlightPlan(
                  flight.getPlan().getRequest(),
                  result.routes().getFirst(),
                  result.dataVersion(),
                  loaded.position().openStop());
          return new Replanned(
              flights.replacePlan(loaded, plan), result.routes().getFirst().change());
        })
        .orElseGet(() -> new Replanned(loaded, null));
  }

  @NotNull
  private static FlownTrade.Actual actualOf(
      @NotNull FlightTickRequest request, @NotNull FlownTrade planned) {
    return new FlownTrade.Actual(
        request.scu() == null ? planned.plannedScu() : request.scu(),
        request.price() == null
            ? planned.plannedPrice()
            : RouteDescriber.hundredths(request.price()));
  }

  @NotNull
  private static TradeRouteProblemException invalidPosition() {
    return new TradeRouteProblemException(
        TradeRouteProblemCode.TRADE_ROUTE_POSITION_INVALID, "error.traderoute.flight.position");
  }

  /**
   * A flight whose rest may have been planned anew.
   *
   * @param flight the flight
   * @param change what the new plan changed, or {@code null} without one
   */
  private record Replanned(@NotNull LoadedFlight flight, @Nullable TradeRouteChange change) {}
}
