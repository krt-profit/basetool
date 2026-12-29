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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search;

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceAge;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCommodityFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteObjective;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteOfferFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RoutePlaceFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteCommodity;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteOffer;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQueries;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteRatings;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.BoxRate;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.LoadingRules;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Seeded markets shaped like the real one: places in star systems, some with several terminals,
 * terminals that trade part of the commodities, prices spread around a commodity's own level.
 */
final class RouteInstances {

  static final Instant NOW = Instant.parse("2954-06-15T12:00:00Z");

  static final LoadingRules LOADING =
      new LoadingRules(
          new BoxRate(120, Map.of(1, 2.0, 2, 3.0, 4, 5.0, 8, 8.0, 16, 12.0, 24, 15.0, 32, 18.0)),
          new BoxRate(120, Map.of(1, 2.0, 2, 3.0, 4, 5.0, 8, 8.0, 16, 12.0, 24, 15.0, 32, 18.0)),
          new BoxRate(150, Map.of(1, 30.0, 32, 680.0)),
          false,
          20,
          300);

  private static final int[] HOLDS = {12, 46, 96, 174, 384, 576, 696, 1_152, 4_608};
  private static final double SYSTEM_RADIUS = 40;
  private static final double SECONDS_PER_DISTANCE = 9;
  private static final double SECONDS_PER_JUMP = 60;
  private static final double SECONDS_PER_CROSSING = 420;

  private final SplittableRandom random;
  private final Map<UUID, double[]> positions = new HashMap<>();

  private RouteInstances(long seed) {
    random = new SplittableRandom(seed);
  }

  /** A market with the flight times between its terminals. */
  record Market(RouteSnapshot snapshot, LegTimes legs) {

    /** The same market with one loading mode everywhere. */
    Market with(LoadingMode mode) {
      Map<UUID, RouteTerminal> terminals = new HashMap<>();
      snapshot
          .terminals()
          .forEach((id, terminal) ->
              terminals.put(
                  id,
                  new RouteTerminal(
                      id,
                      terminal.starSystemId(),
                      terminal.placeId(),
                      terminal.locationKind(),
                      Set.of(mode),
                      terminal.maxContainerScu(),
                      terminal.refuelling(),
                      terminal.armistice(),
                      terminal.monitored())));
      return new Market(
          new RouteSnapshot(
              snapshot.starSystemIds(),
              terminals,
              snapshot.categoryIds(),
              snapshot.commodities(),
              snapshot.loading(),
              snapshot.offers(),
              snapshot.ratings()),
          legs);
    }

    /** The same market with a safety margin in percent. */
    Market withSafetyMargin(int percent) {
      return new Market(
          snapshot.withOffers(
              snapshot.offers().stream().map(offer -> offer.withSafetyMargin(percent)).toList()),
          legs);
    }

    /** The market where the cautious prices of this one are the expected ones. */
    Market atCautiousPrices() {
      return new Market(
          snapshot.withOffers(
              snapshot.offers().stream()
                  .map(offer ->
                      new RouteOffer(
                          offer.terminalId(),
                          offer.commodityId(),
                          offer.side(),
                          offer.cautiousPrice(),
                          offer.scu(),
                          offer.age(),
                          offer.likely(),
                          offer.reportedAt()))
                  .toList()),
          legs);
    }

    /** The terminals in the order of their ids. */
    List<UUID> terminalIds() {
      return snapshot.terminals().keySet().stream().sorted().toList();
    }
  }

  /** Builds a market. */
  static Market market(long seed, int terminals, int commodities) {
    return new RouteInstances(seed).market(terminals, commodities);
  }

  /** Builds a market whose stocks and demands are small and come in whole boxes of 32 SCU. */
  static Market wholeBoxes(long seed, int terminals, int commodities) {
    Market market = market(seed, terminals, commodities);
    SplittableRandom random = new SplittableRandom(seed);
    List<RouteOffer> offers = new ArrayList<>();
    for (UUID commodity : market.snapshot().commodities().keySet().stream().sorted().toList()) {
      long level = random.nextLong(100_000, 5_000_000);
      for (UUID terminal : market.terminalIds()) {
        TradeSide side = random.nextInt(3) == 0 ? TradeSide.PURCHASE : TradeSide.SALE;
        double premium = side == TradeSide.SALE ? random.nextDouble(1, 1.8) : 1;
        offers.add(
            new RouteOffer(
                terminal,
                commodity,
                side,
                Math.round(level * premium * random.nextDouble(0.9, 1.1)),
                WholeBoxReference.BOX * random.nextInt(1, 4),
                TradePriceAge.FRESH,
                true,
                NOW));
      }
    }
    Map<UUID, RouteTerminal> terminalsById = new HashMap<>();
    for (UUID id : market.terminalIds()) {
      RouteTerminal terminal = market.snapshot().terminals().get(id);
      LoadingMode mode = LoadingMode.values()[random.nextInt(LoadingMode.values().length)];
      terminalsById.put(
          id,
          new RouteTerminal(
              id,
              terminal.starSystemId(),
              terminal.placeId(),
              terminal.locationKind(),
              Set.of(mode),
              WholeBoxReference.BOX,
              true,
              true,
              true));
    }
    return new Market(
        new RouteSnapshot(
            Set.of(),
            terminalsById,
            Set.of(),
            market.snapshot().commodities(),
            LOADING,
            offers,
            RouteRatings.NONE),
        market.legs());
  }

  private Market market(int terminalCount, int commodityCount) {
    Map<UUID, RouteTerminal> terminals = new HashMap<>();
    UUID place = id();
    double[] position = position();
    for (int i = 0; i < terminalCount; i++) {
      if (random.nextInt(10) > 1) {
        place = id();
        position = position();
      }
      LocationKind kind = LocationKind.values()[random.nextInt(LocationKind.values().length)];
      RouteTerminal terminal =
          new RouteTerminal(
              id(), null, place, kind, modes(), random.nextInt(4) == 0 ? 8 : 32, true, true, true);
      terminals.put(terminal.id(), terminal);
      positions.put(terminal.id(), position);
    }
    Map<UUID, RouteCommodity> commodities = new HashMap<>();
    List<RouteOffer> offers = new ArrayList<>();
    List<UUID> inOrder = terminals.keySet().stream().sorted().toList();
    for (int i = 0; i < commodityCount; i++) {
      RouteCommodity commodity = new RouteCommodity(id(), Set.of(), false, Set.of());
      commodities.put(commodity.id(), commodity);
      addOffers(commodity.id(), inOrder, offers);
    }
    return new Market(
        new RouteSnapshot(
            Set.of(), terminals, Set.of(), commodities, LOADING, offers, RouteRatings.NONE),
        this::flight);
  }

  /** A few terminals sell a commodity cheaply, more of them buy it for a premium. */
  private void addOffers(UUID commodity, List<UUID> terminals, List<RouteOffer> offers) {
    double level = Math.exp(random.nextDouble(Math.log(5_000), Math.log(3_000_000)));
    double premium = random.nextDouble(1.03, 1.6);
    for (UUID terminal : terminals) {
      int draw = random.nextInt(100);
      if (draw < 7) {
        offers.add(offer(terminal, commodity, TradeSide.PURCHASE, level, random.nextInt(5, 2_000)));
      } else if (draw < 30) {
        Integer demand = random.nextInt(4) == 0 ? null : random.nextInt(5, 3_000);
        offers.add(offer(terminal, commodity, TradeSide.SALE, level * premium, demand));
      }
    }
  }

  private RouteOffer offer(
      UUID terminal, UUID commodity, TradeSide side, double level, @Nullable Integer scu) {
    return new RouteOffer(
        terminal,
        commodity,
        side,
        Math.round(level * random.nextDouble(0.93, 1.07)),
        scu,
        TradePriceAge.FRESH,
        true,
        NOW.minusSeconds(random.nextInt(1, 500_000)));
  }

  private Set<LoadingMode> modes() {
    LoadingMode one = LoadingMode.values()[random.nextInt(LoadingMode.values().length)];
    return random.nextBoolean() ? Set.of(LoadingMode.AUTO_LOAD) : Set.of(one);
  }

  private double[] position() {
    return position(random);
  }

  /** Places something in one of three systems, always the same number at the same spot. */
  static double[] positionOf(long number) {
    return position(new SplittableRandom(number));
  }

  private static double[] position(SplittableRandom random) {
    return new double[] {
      random.nextInt(3),
      random.nextDouble(-SYSTEM_RADIUS, SYSTEM_RADIUS),
      random.nextDouble(-SYSTEM_RADIUS, SYSTEM_RADIUS)
    };
  }

  private double flight(UUID from, UUID to) {
    return flight(positions.get(from), positions.get(to));
  }

  /** Computes the seconds between two positions. */
  static double flight(double[] start, double[] end) {
    double distance = Math.hypot(start[1] - end[1], start[2] - end[2]);
    if (distance == 0) {
      return 0;
    }
    double crossings = Math.abs(start[0] - end[0]);
    return SECONDS_PER_JUMP + distance * SECONDS_PER_DISTANCE + crossings * SECONDS_PER_CROSSING;
  }

  private UUID id() {
    return new UUID(random.nextLong(), random.nextLong());
  }

  /** Draws a ship, with a capital that often decides what it can buy. */
  static RouteShip ship(SplittableRandom random, boolean limited) {
    int hold = HOLDS[random.nextInt(HOLDS.length)];
    Long capital = limited ? (long) (hold * Math.exp(random.nextDouble(5, 9.5))) : null;
    return new RouteShip(
        new UUID(random.nextLong(), random.nextLong()),
        hold,
        capital,
        true,
        hold < 100 ? List.of(1, 2, 4, 8) : List.of(1, 2, 4, 8, 16, 24, 32));
  }

  /** A ship that takes every box size. */
  static RouteShip ship(int hold, @Nullable Long capital) {
    return new RouteShip(new UUID(hold, 1), hold, capital, true, List.of(1, 2, 4, 8, 16, 24, 32));
  }

  /** The same request with stops the route must have. */
  static RouteQuery through(
      RouteQuery query, @Nullable UUID start, @Nullable UUID end, Set<UUID> forced) {
    return new RouteQuery(
        query.ships(),
        query.maxStops(),
        query.roundTrip(),
        start,
        end,
        query.objective(),
        query.timeLimit(),
        query.minimumProfit(),
        query.places(),
        forced,
        query.excludedTerminalIds(),
        Map.of(),
        query.commodities(),
        query.offers(),
        query.overheads(),
        query.plannedRuns());
  }

  /** Asks for a route without any filter. */
  static RouteQuery query(
      List<RouteShip> ships, int maxStops, boolean roundTrip, RouteObjective objective) {
    return new RouteQuery(
        ships,
        maxStops,
        roundTrip,
        null,
        null,
        objective,
        null,
        objective == RouteObjective.FASTEST ? 50_000L : null,
        RoutePlaceFilters.DEFAULT,
        Set.of(),
        Set.of(),
        Map.of(),
        RouteCommodityFilters.DEFAULT,
        RouteOfferFilters.DEFAULT,
        RouteQueries.OVERHEADS,
        1);
  }

  /** The same request without some commodities. */
  static RouteQuery excluding(RouteQuery query, Set<UUID> commodities) {
    return new RouteQuery(
        query.ships(),
        query.maxStops(),
        query.roundTrip(),
        query.startTerminalId(),
        query.endTerminalId(),
        query.objective(),
        query.timeLimit(),
        query.minimumProfit(),
        query.places(),
        query.forcedTerminalIds(),
        query.excludedTerminalIds(),
        query.pinnedPositions(),
        query.commodities().withExcludedIds(commodities),
        query.offers(),
        query.overheads(),
        query.plannedRuns());
  }

  /** The same request, flown several times. */
  static RouteQuery repeated(RouteQuery query, int runs) {
    return new RouteQuery(
        query.ships(),
        query.maxStops(),
        query.roundTrip(),
        query.startTerminalId(),
        query.endTerminalId(),
        query.objective(),
        query.timeLimit(),
        query.minimumProfit(),
        query.places(),
        query.forcedTerminalIds(),
        query.excludedTerminalIds(),
        Map.of(),
        query.commodities(),
        query.offers(),
        query.overheads(),
        runs);
  }

  /** The same request with a time limit. */
  static RouteQuery within(RouteQuery query, Duration limit) {
    return new RouteQuery(
        query.ships(),
        query.maxStops(),
        query.roundTrip(),
        query.startTerminalId(),
        query.endTerminalId(),
        RouteObjective.MAX_PROFIT,
        limit,
        null,
        query.places(),
        query.forcedTerminalIds(),
        query.excludedTerminalIds(),
        Map.of(),
        query.commodities(),
        query.offers(),
        query.overheads(),
        query.plannedRuns());
  }
}
