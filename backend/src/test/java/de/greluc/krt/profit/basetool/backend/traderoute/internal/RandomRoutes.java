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

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceAge;
import de.greluc.krt.profit.basetool.backend.traderoute.api.CautiousEarnings;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingAggregate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingShare;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteMark;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopEstimate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopViolation;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteChange;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteChangeLine;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteDetour;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteFigures;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteLeg;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteLegPoint;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteLegSection;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteLot;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteShare;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteTunnel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelEstimate;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntFunction;
import java.util.random.RandomGenerator;
import java.util.stream.IntStream;

/** Makes trade routes of the largest size with random values. */
public final class RandomRoutes {

  private static final int STOPS = 10;
  private static final int SHIPS = 10;
  private static final int LOTS = 20;

  private final RandomGenerator random = RandomGenerator.of("L64X128MixRandom");

  /** Makes a route with marks and a comparison, as an edit answers it. */
  public TradeRoute route() {
    return route(Set.of(StopEstimate.values()[0]), Set.of(TravelEstimate.values()[0]));
  }

  /** Makes such a route that is marked as an estimate while no stop or leg says why. */
  public TradeRoute routeWithoutReasons() {
    return route(Set.of(), Set.of());
  }

  private TradeRoute route(Set<StopEstimate> atStops, Set<TravelEstimate> onLegs) {
    List<TradeRouteLot> lots = listed(LOTS, this::lot);
    return new TradeRoute(
        name() + " - " + name(),
        amount(),
        random.nextDouble(9_000),
        amount(),
        amount(),
        amount(),
        cautious(),
        3,
        time(),
        true,
        true,
        listed(STOPS, _ -> stop(atStops)),
        listed(STOPS, _ -> leg(onLegs)),
        lots,
        listed(
            SHIPS,
            _ ->
                new TradeRouteShare(
                    UUID.randomUUID(), amount(), amount(), amount(), amount(), cautious())),
        List.of(new RouteMark(UUID.randomUUID(), UUID.randomUUID(), TradeSide.PURCHASE, 12)),
        Set.of(UUID.randomUUID()),
        Set.of(UUID.randomUUID()),
        new TradeRouteChange(true, figures(), listed(LOTS, _ -> line())));
  }

  private TradeRouteStop stop(Set<StopEstimate> estimates) {
    return new TradeRouteStop(
        UUID.randomUUID(),
        name(),
        UUID.randomUUID(),
        name(),
        name(),
        UUID.randomUUID(),
        "Stanton",
        LocationKind.CITY,
        rating(RatingObject.danger(UUID.randomUUID())),
        rating(RatingObject.bugs(UUID.randomUUID())),
        Set.of(StopViolation.values()[0]),
        true,
        true,
        listed(4, _ -> trade()),
        random.nextDouble(900),
        random.nextDouble(900),
        random.nextDouble(900),
        estimates,
        Set.of(LoadingMode.values()[0]),
        random.nextLong(100_000),
        List.of());
  }

  private TradeRouteTrade trade() {
    return new TradeRouteTrade(
        UUID.randomUUID(),
        name(),
        TradeSide.SALE,
        random.nextInt(9_000),
        perShip(),
        amount(),
        amount(),
        amount(),
        random.nextInt(9_000),
        TradePriceAge.FRESH,
        time(),
        true,
        rating(RatingObject.availability(UUID.randomUUID(), UUID.randomUUID(), TradeSide.SALE)),
        null);
  }

  private static RatingAggregate rating(RatingObject object) {
    return new RatingAggregate(
        object,
        new BigDecimal("2.5"),
        5,
        3,
        object.scale().steps().stream()
            .map(step -> new RatingShare(step, new BigDecimal("20")))
            .toList());
  }

  private TradeRouteLeg leg(Set<TravelEstimate> estimates) {
    return new TradeRouteLeg(
        random.nextDouble(900),
        random.nextDouble(1e12),
        null,
        estimates,
        listed(5, _ -> new TradeRouteLegPoint(UUID.randomUUID(), name(), name())),
        listed(
            3,
            _ ->
                new TradeRouteLegSection(
                    TradeRouteLegSection.Kind.values()[0],
                    random.nextDouble(1e12),
                    new TradeRouteTunnel("Stanton", "Pyro"))),
        new TradeRouteDetour(List.of(), 12.5, 1e9));
  }

  private TradeRouteLot lot(int number) {
    int buy = number % (STOPS - 1);
    return new TradeRouteLot(UUID.randomUUID(), buy, buy + 1, perShip(), amount(), amount());
  }

  private TradeRouteChangeLine line() {
    return new TradeRouteChangeLine(
        TradeRouteChangeLine.Status.values()[0],
        UUID.randomUUID(),
        name(),
        UUID.randomUUID(),
        name(),
        UUID.randomUUID(),
        name(),
        random.nextInt(9_000),
        random.nextInt(9_000),
        perShip(),
        perShip());
  }

  private TradeRouteFigures figures() {
    return new TradeRouteFigures(
        amount(),
        1.5,
        amount(),
        listed(SHIPS, _ -> amount()),
        listed(SHIPS, _ -> amount()),
        cautious());
  }

  private CautiousEarnings cautious() {
    return new CautiousEarnings(amount(), amount(), amount());
  }

  private List<Integer> perShip() {
    return listed(SHIPS, _ -> random.nextInt(900));
  }

  private BigDecimal amount() {
    return BigDecimal.valueOf(random.nextLong(9_000_000_000L), 2);
  }

  private String name() {
    return "Terminal " + Long.toString(random.nextLong(Long.MAX_VALUE), Character.MAX_RADIX);
  }

  private Instant time() {
    return Instant.ofEpochSecond(random.nextLong(4_000_000_000L));
  }

  private static <T> List<T> listed(int count, IntFunction<T> made) {
    return IntStream.range(0, count).mapToObj(made).toList();
  }
}
