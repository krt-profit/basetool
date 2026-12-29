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

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeCatalogueLabels;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightHistoryDetail;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightOutcome;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ConcealedDrives;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteDescriber;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteLiveSync;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightState;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlownTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Ends flights and keeps them in their members' histories (REQ-TRADE-149, REQ-TRADE-150). */
@Service
@RequiredArgsConstructor
public class FlightEnding {

  /** How many ended flights a member keeps. */
  public static final int MOST_KEPT = 100;

  private static final Comparator<FlownTrade> FLYING_ORDER =
      Comparator.<FlownTrade>comparingInt(job -> job.key().stop())
          .thenComparing(job -> job.key().side(), Comparator.reverseOrder())
          .thenComparing(job -> job.key().commodityId())
          .thenComparingInt(job -> job.key().ship());

  private final RunningFlights flights;
  private final FlightRepository repository;
  private final EndedFlightRepository history;
  private final TradeCatalogueLabels labels;
  private final FlightMetrics metrics;
  private final TradeRouteLiveSync liveSync;
  private final MissionFlightDesk missions;
  private final Clock clock;
  private final FlownPrices prices;

  /**
   * Completes a flight at its last stop.
   *
   * @param owner who completes it
   * @param flightId the flight
   * @param routeCounter the counter the caller sees
   * @return the entry of the history
   * @throws TradeRouteProblemException when the member flies no such route or the convoy is not at
   *     the last stop
   */
  @NotNull
  @Transactional
  public UUID finish(@NotNull JobOwner owner, @NotNull UUID flightId, long routeCounter) {
    LoadedFlight loaded = flights.lock(flightId, owner);
    flights.requireCurrent(loaded.flight(), routeCounter);
    if (loaded.position().isOnLeg() || loaded.position().stop() != loaded.terminals().size() - 1) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTE_POSITION_INVALID,
          "error.traderoute.flight.notLastStop");
    }
    prices.contribute(loaded, loaded.position().stop());
    return end(loaded, FlightEnd.FINISHED, owner.memberId());
  }

  /**
   * Gives a flight up; one of a mission only as its manager (REQ-TRADE-137).
   *
   * @param owner who gives it up
   * @param flightId the flight
   * @param routeCounter the counter the caller sees
   * @return the entry of the history
   * @throws TradeRouteProblemException when the member flies no such route
   */
  @NotNull
  @Transactional
  public UUID abandon(@NotNull JobOwner owner, @NotNull UUID flightId, long routeCounter) {
    LoadedFlight loaded = flights.lock(flightId, owner);
    Flight flight = loaded.flight();
    if (flight.isOfMission()) {
      missions.requireManager(flight.flownRouteId());
    }
    flights.requireCurrent(flight, routeCounter);
    return end(loaded, FlightEnd.ABANDONED, owner.memberId());
  }

  /**
   * Moves a locked flight into its member's history, or to the ended flights of its mission route.
   *
   * @param loaded the flight
   * @param cause why it ends
   * @param memberId who ends it, or {@code null} for whoever acts at present
   * @return the entry
   */
  @NotNull
  @Transactional(propagation = Propagation.MANDATORY)
  UUID end(@NotNull LoadedFlight loaded, @NotNull FlightEnd cause, @Nullable UUID memberId) {
    Flight flight = loaded.flight();
    final EndedFlight entry = history.saveAndFlush(entryOf(loaded, cause.getOutcome()));
    if (!flight.isOfMission()) {
      history.deleteBeyond(flight.pilotId(), MOST_KEPT);
      liveSync.flightHistoryChanged(flight.pilotId());
    }
    repository.delete(flight);
    repository.flush();
    metrics.ended(flight, cause.getOutcome());
    flights.announce(
        flight,
        memberId,
        new FlightEvent.Ended(
            cause, entry.getStopReached(), entry.getEarnedProfit(), entry.getPlannedProfit()));
    return entry.getId();
  }

  @NotNull
  private EndedFlight entryOf(@NotNull LoadedFlight loaded, @NotNull FlightOutcome outcome) {
    Flight flight = loaded.flight();
    FlightState state = loaded.state();
    FlightPlan plan = flight.getPlan();
    ConcealedDrives concealed = flight.loadoutDrives();
    List<RouteJobShip> told = concealed.without(plan.getRequest(), flight.getShips());
    EndedFlight entry = new EndedFlight();
    entry.setUserId(flight.getUserId());
    entry.setMissionRouteId(flight.getMissionRouteId());
    entry.setStartId(flight.getStartId());
    entry.setSourceKind(flight.getSourceKind());
    entry.setOutcome(outcome);
    entry.setStopReached(state.position().stop() + 1);
    entry.setStopCount(plan.getRoute().stops().size());
    entry.setShipCount(flight.getShips().size());
    entry.setTitle(plan.getRoute().title());
    entry.setEarnedProfit(RouteDescriber.money(state.done().earned()));
    entry.setPlannedProfit(flight.getPlannedProfit());
    entry.setEndedAt(clock.instant().truncatedTo(ChronoUnit.MICROS));
    entry.setShips(told);
    entry.setRequest(concealed.without(plan.getRequest()));
    entry.setRoute(UntimedRoute.of(plan.getRoute()).toldWith(told));
    entry.setDataVersion(plan.getDataVersion());
    entry.setTrades(tradesOf(state));
    return entry;
  }

  @NotNull
  private List<FlightHistoryDetail.Trade> tradesOf(@NotNull FlightState state) {
    Map<UUID, String> names =
        labels.commodityNames(
            state.jobs().stream().map(job -> job.key().commodityId()).collect(Collectors.toSet()));
    return state.jobs().stream()
        .sorted(FLYING_ORDER)
        .map(job -> tradeOf(job, names.get(job.key().commodityId())))
        .toList();
  }

  @NotNull
  private static FlightHistoryDetail.Trade tradeOf(
      @NotNull FlownTrade job, @Nullable String commodityName) {
    FlownTrade.Actual actual = job.actual();
    return new FlightHistoryDetail.Trade(
        job.key().stop(),
        job.key().ship(),
        job.key().commodityId(),
        commodityName,
        job.key().side(),
        job.plannedScu(),
        RouteDescriber.money(job.plannedPrice()),
        actual == null ? null : (Integer) actual.scu(),
        actual == null ? null : RouteDescriber.money(actual.price()));
  }
}
