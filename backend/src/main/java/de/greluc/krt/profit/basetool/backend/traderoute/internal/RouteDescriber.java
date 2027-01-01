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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeCatalogueLabels;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeTerminalLabel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.CautiousEarnings;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopSequenceText;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopViolation;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeLoadingAdvice;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteDetour;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteLeg;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteLegSection;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteLot;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteShare;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteTunnel;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteOffer;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteRatings;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.Underway;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.PlannedStop;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.RouteLot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.RoutePlan;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.ShipResult;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.TradeLine;
import de.greluc.krt.profit.basetool.backend.travel.api.Detour;
import de.greluc.krt.profit.basetool.backend.travel.api.PathPoint;
import de.greluc.krt.profit.basetool.backend.travel.api.PathSection;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelLeg;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/** Turns the engine's routes into the ones the channels show. */
@Component
@RequiredArgsConstructor
public class RouteDescriber {

  private static final int CENTS = 2;
  private static final long HUNDREDTHS = 100;
  private static final BigDecimal SECONDS_PER_HOUR = BigDecimal.valueOf(3_600);

  /** The landing that hands over the cargo aboard; the join with the done stops drops it. */
  private static final TradeRouteStop ABOARD =
      new TradeRouteStop(
          Underway.ABOARD,
          "",
          null,
          null,
          null,
          null,
          null,
          LocationKind.OTHER,
          null,
          null,
          Set.of(),
          false,
          false,
          List.of(),
          0,
          0,
          0,
          Set.of(),
          Set.of(),
          null,
          List.of());

  private final TradeCatalogueLabels labels;

  /**
   * Writes the stops of a route as its title.
   *
   * @param stops the stops, a round trip's return included
   * @return the title
   */
  @NotNull
  public static String titleOf(@NotNull List<TradeRouteStop> stops) {
    return StopSequenceText.of(
        stops.stream()
            .map(stop -> Objects.requireNonNullElse(stop.placeName(), stop.terminalName()))
            .toList(),
        StopSequenceText.DISPLAY_BUDGET);
  }

  /**
   * Describes some routes.
   *
   * @param routes the routes
   * @param request the request they answer
   * @return the routes in the same order
   */
  @NotNull
  @Unmodifiable
  public List<TradeRoute> describe(
      @NotNull List<ComputedRoute> routes, @NotNull ResolvedRequest request) {
    RouteNames names = namesOf(routes);
    RouteLoadingChecks loading =
        new RouteLoadingChecks(request.data().catalogue().prices(), request.snapshot().terminals());
    return routes.stream().map(route -> describe(route, request, names, loading)).toList();
  }

  @NotNull
  private static TradeRoute describe(
      @NotNull ComputedRoute route,
      @NotNull ResolvedRequest request,
      @NotNull RouteNames names,
      @NotNull RouteLoadingChecks loading) {
    RoutePlan plan = route.plan();
    List<List<TradeLoadingAdvice>> advice =
        loading.check(plan.stops(), plan.lots(), request.query().ships());
    boolean roundTrip = request.query().roundTrip();
    List<UUID> landings = plan.stops().stream().map(PlannedStop::terminalId).toList();
    List<Set<StopViolation>> broken =
        new StopViolations(request)
            .of(roundTrip ? landings.subList(0, landings.size() - 1) : landings);
    List<TradeRouteStop> stops =
        IntStream.range(0, landings.size())
            .mapToObj(stop ->
                describe(
                    plan.stops().get(stop),
                    broken.get(stop % broken.size()),
                    request.snapshot(),
                    names,
                    advice.get(stop)))
            .toList();
    OptionalDouble duration = plan.seconds();
    Double seconds = duration.isPresent() ? duration.getAsDouble() : null;
    return new TradeRoute(
        titleOf(stops),
        money(plan.expectedProfit()),
        seconds,
        perHour(plan.expectedProfit(), seconds),
        money(plan.ships().stream().mapToLong(ShipResult::capital).sum()),
        money(plan.ships().stream().mapToLong(ship -> ship.expected().revenue()).sum()),
        cautious(
            plan.profit(),
            plan.ships().stream().mapToLong(ship -> ship.cautious().revenue()).sum(),
            seconds),
        plan.runsCovered().isPresent() ? plan.runsCovered().getAsInt() : null,
        plan.oldestPrice(),
        route.isEstimated() || request.hasEstimatedShip(),
        roundTrip,
        stops,
        route.legs().stream().map(leg -> describe(leg, names)).toList(),
        plan.lots().stream().map(RouteDescriber::describe).toList(),
        shares(plan, request.query().ships(), seconds),
        List.of(),
        Set.of(),
        missing(request.forced(), stops),
        null);
  }

  @NotNull
  private static TradeRouteStop describe(
      @NotNull PlannedStop stop,
      @NotNull Set<StopViolation> violations,
      @NotNull RouteSnapshot snapshot,
      @NotNull RouteNames names,
      @NotNull List<TradeLoadingAdvice> advice) {
    if (stop.terminalId().equals(Underway.ABOARD)) {
      return ABOARD;
    }
    TradeTerminalLabel label = names.terminal(stop.terminalId());
    RouteTerminal terminal = Objects.requireNonNull(snapshot.terminals().get(stop.terminalId()));
    RouteRatings ratings = snapshot.ratings();
    return new TradeRouteStop(
        stop.terminalId(),
        label.name(),
        terminal.placeId(),
        label.placeName(),
        label.bodyName(),
        names.bodies().get(stop.terminalId()),
        label.starSystemName(),
        terminal.locationKind(),
        ratings.dangerAt(terminal),
        ratings.bugsOf(terminal.id()),
        violations,
        false,
        false,
        stop.trades().stream().map(trade -> describe(trade, ratings, names)).toList(),
        stop.overheadSeconds(),
        stop.surchargeSeconds(),
        stop.loadingSeconds(),
        stop.ships().stream()
            .flatMap(ship -> ship.estimates().stream())
            .collect(Collectors.toSet()),
        stop.loadingModes(),
        stop.autoLoadFee(),
        advice);
  }

  @NotNull
  private static TradeRouteTrade describe(
      @NotNull TradeLine trade, @NotNull RouteRatings ratings, @NotNull RouteNames names) {
    RouteOffer offer = trade.offer();
    return new TradeRouteTrade(
        offer.commodityId(),
        names.commodity(offer.commodityId()),
        offer.side(),
        trade.scu(),
        trade.scuPerShip(),
        money(offer.price()),
        money(offer.cautiousPrice()),
        money(offer.lastPrice()),
        offer.scu(),
        offer.age(),
        offer.reportedAt(),
        offer.likely(),
        ratings.availabilityOf(offer),
        null);
  }

  @NotNull
  private static TradeRouteLot describe(@NotNull RouteLot lot) {
    return new TradeRouteLot(
        lot.commodityId(),
        lot.buyStop(),
        lot.sellStop(),
        lot.scuPerShip(),
        money(lot.purchasePrice()),
        money(lot.salePrice()));
  }

  @NotNull
  private static TradeRouteLeg describe(@NotNull TravelLeg leg, @NotNull RouteNames names) {
    return switch (leg) {
      case TravelLeg.Known known ->
          new TradeRouteLeg(
              known.seconds(),
              known.metres(),
              null,
              known.estimates(),
              known.path().stream().map(names::point).toList(),
              known.sections().stream().map(RouteDescriber::describe).toList(),
              known.detour() == null ? null : describe(known.detour()));
      case TravelLeg.Unknown unknown ->
          new TradeRouteLeg(null, null, unknown.gap(), Set.of(), List.of(), List.of(), null);
      case TravelLeg.Unreachable _ ->
          throw new IllegalStateException("A route flies no unreachable leg");
    };
  }

  @NotNull
  private static TradeRouteLegSection describe(@NotNull PathSection section) {
    return switch (section) {
      case PathSection.Jump jump ->
          new TradeRouteLegSection(TradeRouteLegSection.Kind.JUMP, jump.metres(), null);
      case PathSection.Arc arc ->
          new TradeRouteLegSection(TradeRouteLegSection.Kind.ARC, arc.metres(), null);
      case PathSection.Crossing crossing ->
          new TradeRouteLegSection(
              TradeRouteLegSection.Kind.CROSSING,
              crossing.metres(),
              new TradeRouteTunnel(
                  crossing.edge().from().starSystemName(), crossing.edge().to().starSystemName()));
    };
  }

  @NotNull
  private static TradeRouteDetour describe(@NotNull Detour detour) {
    return new TradeRouteDetour(
        detour.closed().stream()
            .map(tunnel ->
                new TradeRouteDetour.Closure(
                    new TradeRouteTunnel(
                        tunnel.connection().first().starSystemName(),
                        tunnel.connection().second().starSystemName()),
                    tunnel.reason()))
            .toList(),
        detour.extraSeconds(),
        detour.extraMetres());
  }

  /**
   * Reads the names some routes need.
   *
   * @param routes the routes
   * @return the names
   */
  @NotNull
  RouteNames namesOf(@NotNull List<ComputedRoute> routes) {
    Set<UUID> terminals = new HashSet<>();
    Set<UUID> commodities = new HashSet<>();
    Set<UUID> mapObjects = new HashSet<>();
    for (ComputedRoute route : routes) {
      for (PlannedStop stop : route.plan().stops()) {
        terminals.add(stop.terminalId());
        stop.trades().forEach(trade -> commodities.add(trade.offer().commodityId()));
      }
      route.legs().stream()
          .flatMap(leg -> pointsOf(leg).stream())
          .forEach(point -> {
            if (point instanceof PathPoint.MapObject(UUID id)) {
              mapObjects.add(id);
            }
          });
    }
    return new RouteNames(
        labels.terminalLabels(terminals),
        labels.commodityNames(commodities),
        labels.visibleMapObjects(mapObjects),
        labels.visibleBodies(terminals));
  }

  @NotNull
  private static Set<UUID> missing(@NotNull Set<UUID> forced, @NotNull List<TradeRouteStop> stops) {
    Set<UUID> missing = new HashSet<>(forced);
    stops.forEach(stop -> missing.remove(stop.terminalId()));
    return missing;
  }

  @NotNull
  private static List<TradeRouteShare> shares(
      @NotNull RoutePlan plan, @NotNull List<RouteShip> ships, @Nullable Double seconds) {
    return IntStream.range(0, ships.size())
        .mapToObj(ship -> {
          ShipResult result = plan.ships().get(ship);
          return new TradeRouteShare(
              ships.get(ship).shipTypeId(),
              money(result.capital()),
              money(result.expected().revenue()),
              money(result.expected().profit()),
              perHour(result.expected().profit(), seconds),
              cautious(result.cautious().profit(), result.cautious().revenue(), seconds));
        })
        .toList();
  }

  @NotNull
  private static List<PathPoint> pointsOf(@NotNull TravelLeg leg) {
    return leg instanceof TravelLeg.Known known ? known.path() : List.of();
  }

  /**
   * Describes what some cargo earns with the safety margin.
   *
   * @param profit the profit in hundredths of an aUEC
   * @param revenue the revenue in hundredths of an aUEC
   * @param seconds the duration, or {@code null} when it is unknown
   * @return the earnings
   */
  @NotNull
  public static CautiousEarnings cautious(long profit, long revenue, @Nullable Double seconds) {
    return new CautiousEarnings(money(profit), money(revenue), perHour(profit, seconds));
  }

  /** Turns hundredths of an aUEC into aUEC. */
  @NotNull
  public static BigDecimal money(long hundredths) {
    return BigDecimal.valueOf(hundredths, CENTS);
  }

  /**
   * Turns an amount in aUEC into hundredths.
   *
   * @param amount the amount, exact to the hundredth
   * @return the hundredths of an aUEC
   */
  public static long hundredths(@NotNull BigDecimal amount) {
    return amount.movePointRight(CENTS).longValueExact();
  }

  /**
   * Turns whole aUEC into hundredths.
   *
   * @param amount the aUEC
   * @return the hundredths of an aUEC
   */
  public static long hundredths(long amount) {
    return Math.multiplyExact(amount, HUNDREDTHS);
  }

  /**
   * Rounds down to whole aUEC.
   *
   * @param hundredths hundredths of an aUEC
   * @return the aUEC
   */
  public static long wholeAuec(long hundredths) {
    return Math.floorDiv(hundredths, HUNDREDTHS);
  }

  /**
   * Divides a profit by the hours it takes.
   *
   * @param hundredths the profit in hundredths of an aUEC
   * @param seconds the duration, or {@code null} when it is unknown
   * @return aUEC per hour, or {@code null} without a duration
   */
  @Nullable
  public static BigDecimal perHour(long hundredths, @Nullable Double seconds) {
    if (seconds == null || seconds <= 0) {
      return null;
    }
    return money(hundredths)
        .multiply(SECONDS_PER_HOUR)
        .divide(BigDecimal.valueOf(seconds), CENTS, RoundingMode.HALF_UP);
  }
}
