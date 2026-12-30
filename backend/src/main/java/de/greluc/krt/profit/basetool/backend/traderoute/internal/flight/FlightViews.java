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
import de.greluc.krt.profit.basetool.backend.identity.api.UserReferenceDto;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightCargo;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightLoadingJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightSourceKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteChange;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ConcealedDrives;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteDataSource;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteDescriber;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightState;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlownTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.ShipAccount;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.unit.UnitRouteService;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Shows a running flight. */
@Component
@RequiredArgsConstructor
class FlightViews {

  /** A stop's sales come first, since they make the room for its purchases. */
  private static final Comparator<FlightLoading> FLYING_ORDER =
      Comparator.comparingInt(FlightLoading::getStopIndex)
          .thenComparing(FlightLoading::getSide, Comparator.reverseOrder())
          .thenComparing(FlightLoading::getCommodityId)
          .thenComparingInt(FlightLoading::getShipIndex);

  private final EditSteps steps;
  private final FlightShips ships;
  private final RouteDataSource data;
  private final TradeCatalogueLabels labels;
  private final MissionFlightDesk missions;
  private final UnitRouteService units;

  /**
   * Describes a flight; of one of a mission only what the caller may see.
   *
   * @param loaded the flight
   * @param change what the re-plan of the present write changed, or {@code null} without one
   * @return the flight
   */
  @NotNull
  MemberFlight of(@NotNull LoadedFlight loaded, @Nullable TradeRouteChange change) {
    Flight flight = loaded.flight();
    FlightPlan plan = flight.getPlan();
    FlightState state = loaded.state();
    Map<UUID, String> names = namesOf(state);
    MissionFlightDesk.Seat seat =
        flight.isOfMission()
            ? missions.seatOf(
                flight.flownRouteId(), flight.getFleet(), flight.getShips(), flight.loadoutDrives())
            : null;
    ConcealedDrives concealed = seat == null ? ConcealedDrives.NONE : seat.concealed();
    List<RouteJobShip> told = concealed.without(plan.getRequest(), flight.getShips());
    Map<UUID, UserReferenceDto> tickers = tickersOf(loaded);
    return new MemberFlight(
        flight.getId(),
        flight.getStartId(),
        flight.startedFrom(),
        flight.getSourceKind(),
        sourceOf(flight, FlightSourceKind.SAVED),
        sourceOf(flight, FlightSourceKind.UNIT),
        nameOf(flight, seat),
        flight.getStartedAt(),
        flight.getLastWriteAt(),
        flight.getLastClient(),
        flight.getLastDevice(),
        flight.getPositionStep(),
        flight.getStepCounter(),
        flight.getRouteCounter(),
        concealed.without(plan.getRequest()),
        told,
        plan.getRoute().toldWith(told),
        plan.getDataVersion(),
        !data.current().version().equals(plan.getDataVersion()),
        loaded.loadings().stream()
            .sorted(FLYING_ORDER)
            .map(loading -> describe(loading, names, tickers))
            .toList(),
        shipsOf(
            state,
            seat == null ? ships.today(flight) : FlightShips.Today.of(seat.ships()),
            names,
            concealed),
        RouteDescriber.money(state.done().earned()),
        RouteDescriber.money(state.all().planned()),
        RouteDescriber.money(state.allCautious().planned()),
        RouteDescriber.money(state.done().aboardCost()),
        steps.undoable(flight),
        steps.repeatable(flight),
        change,
        seat == null ? null : seat.part());
  }

  @NotNull
  private Map<UUID, UserReferenceDto> tickersOf(@NotNull LoadedFlight loaded) {
    Set<UUID> members =
        loaded.loadings().stream()
            .map(FlightLoading::getTickedBy)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
    return members.isEmpty() ? Map.of() : missions.namesOf(members);
  }

  /** Reads what others named as it is called at present; only the member's own name is a copy. */
  @Nullable
  private String nameOf(@NotNull Flight flight, @Nullable MissionFlightDesk.Seat seat) {
    return switch (flight.getSourceKind()) {
      case SAVED -> flight.getSourceName();
      case UNIT -> units.nameOf(Objects.requireNonNull(flight.getSourceId())).orElse(null);
      case MISSION -> Objects.requireNonNull(seat).routeName();
      case COMPUTED, SHARED -> null;
    };
  }

  @Nullable
  private static UUID sourceOf(@NotNull Flight flight, @NotNull FlightSourceKind kind) {
    return flight.getSourceKind() == kind ? flight.getSourceId() : null;
  }

  @NotNull
  private Map<UUID, String> namesOf(@NotNull FlightState state) {
    return labels.commodityNames(
        state.jobs().stream().map(job -> job.key().commodityId()).collect(Collectors.toSet()));
  }

  @NotNull
  private static FlightLoadingJob describe(
      @NotNull FlightLoading loading,
      @NotNull Map<UUID, String> names,
      @NotNull Map<UUID, UserReferenceDto> tickers) {
    FlownTrade job = loading.job();
    Long version = loading.getVersion();
    return new FlightLoadingJob(
        loading.getId(),
        job.key().stop(),
        job.key().ship(),
        job.key().commodityId(),
        names.get(job.key().commodityId()),
        job.key().side(),
        job.plannedScu(),
        RouteDescriber.money(job.plannedPrice()),
        job.actual() == null ? null : (Integer) job.actual().scu(),
        job.actual() == null ? null : RouteDescriber.money(job.actual().price()),
        version == null ? 0 : version,
        loading.getTickedBy() == null ? null : tickers.get(loading.getTickedBy()));
  }

  @NotNull
  private List<FlightShip> shipsOf(
      @NotNull FlightState state,
      @NotNull FlightShips.Today today,
      @NotNull Map<UUID, String> names,
      @NotNull ConcealedDrives concealed) {
    List<ShipAccount> accounts = state.done().ships();
    List<@Nullable Long> cash = state.cashAtHand();
    return IntStream.range(0, accounts.size())
        .mapToObj(ship -> {
          Long atHand = cash.get(ship);
          return new FlightShip(
              atHand == null ? null : RouteDescriber.money(atHand),
              cargoOf(accounts.get(ship), names),
              today.gone().contains(ship),
              today.changed().contains(ship) && !concealed.entries().contains(ship));
        })
        .toList();
  }

  @NotNull
  private static List<FlightCargo> cargoOf(
      @NotNull ShipAccount account, @NotNull Map<UUID, String> names) {
    return account.aboard().entrySet().stream()
        .sorted(Map.Entry.comparingByKey())
        .map(stock ->
            new FlightCargo(
                stock.getKey(),
                names.get(stock.getKey()),
                stock.getValue().scu(),
                RouteDescriber.money(stock.getValue().cost())))
        .toList();
  }
}
