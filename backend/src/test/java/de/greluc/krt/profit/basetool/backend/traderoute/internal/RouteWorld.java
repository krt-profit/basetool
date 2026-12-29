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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeCatalogueLabels;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeMapLabel;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeOfferFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePrice;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceLimits;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeTerminalLabel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.KindMinutes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingAggregate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCommodityFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteObjective;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteOfferFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RoutePlaceFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteStopTimes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteCommodity;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQueries;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteRatings;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.RouteAvoidances;
import de.greluc.krt.profit.basetool.backend.travel.internal.geometry.StarmapGeometry;
import de.greluc.krt.profit.basetool.backend.travel.internal.geometry.TravelFactsBuilder;
import de.greluc.krt.profit.basetool.backend.travel.internal.time.TravelTimes;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A small hand-made world with named terminals, one million kilometres apart each on a line, for
 * the tests of whole computations. Every terminal is a city with a loading dock.
 */
public final class RouteWorld implements TradeCatalogueLabels {

  /** The time every request is asked at. */
  public static final Instant NOW = Instant.parse("2954-06-15T12:00:00Z");

  private static final PriceRules PRICE_RULES = new PriceRules(new TradePriceLimits(7, 15), 3, 5);
  private static final double GAP = 1e9;
  private static final long ENOUGH = 1_000;

  private final TravelFactsBuilder places = new TravelFactsBuilder();
  private final Map<UUID, String> names = new HashMap<>();
  private final Map<UUID, RouteTerminal> terminals = new HashMap<>();
  private final Map<UUID, RouteCommodity> commodities = new HashMap<>();
  private final List<TradeOfferFacts> prices = new ArrayList<>();
  private final List<FlyingShip> ships = new ArrayList<>();
  private final Map<RatingObject, RatingAggregate> ratings = new HashMap<>();

  /**
   * Returns the id behind a name.
   *
   * @param name the name of a terminal or commodity
   * @return its id
   */
  public static UUID id(String name) {
    return TravelFactsBuilder.id(name);
  }

  /**
   * Adds terminals, each further away than the one before.
   *
   * @param added their names
   * @return this world
   */
  public RouteWorld terminals(String... added) {
    for (String name : added) {
      String station = "station of " + name;
      places.station(station, terminals.size() * GAP, 0).terminal(name, null, station);
      names.put(id(name), name);
      terminals.put(
          id(name),
          new RouteTerminal(
              id(name),
              null,
              id(station),
              LocationKind.CITY,
              Set.of(LoadingMode.LOADING_DOCK),
              32,
              true,
              true,
              true));
    }
    return this;
  }

  /**
   * Lets members report bugs of a terminal.
   *
   * @param terminal the terminal
   * @param mean what they report on average
   * @return this world
   */
  public RouteWorld bugs(UUID terminal, int mean) {
    RatingObject object = RatingObject.bugs(terminal);
    ratings.put(object, new RatingAggregate(object, BigDecimal.valueOf(mean), 3, 0, null));
    return this;
  }

  /**
   * Lets a terminal sell a commodity.
   *
   * @param terminal the terminal's name
   * @param commodity the commodity's name
   * @param price the aUEC per SCU
   * @return this world
   */
  public RouteWorld sells(String terminal, String commodity, long price) {
    return offer(terminal, commodity, BigDecimal.valueOf(price), null);
  }

  /**
   * Lets a terminal buy a commodity.
   *
   * @param terminal the terminal's name
   * @param commodity the commodity's name
   * @param price the aUEC per SCU
   * @return this world
   */
  public RouteWorld buys(String terminal, String commodity, long price) {
    return offer(terminal, commodity, null, BigDecimal.valueOf(price));
  }

  /**
   * Adds a price row as reported.
   *
   * @param row the row
   * @return this world
   */
  public RouteWorld reports(TradeOfferFacts row) {
    UUID commodity = row.commodityId();
    commodities.putIfAbsent(commodity, new RouteCommodity(commodity, Set.of(), false, Set.of()));
    prices.add(row);
    return this;
  }

  private RouteWorld offer(
      String terminal,
      String commodity,
      @Nullable BigDecimal purchasePrice,
      @Nullable BigDecimal salePrice) {
    names.put(id(commodity), commodity);
    commodities.put(id(commodity), new RouteCommodity(id(commodity), Set.of(), false, Set.of()));
    prices.add(
        new TradeOfferFacts(
            id(terminal),
            id(commodity),
            TradePrice.of(purchasePrice, null),
            purchasePrice == null ? null : ENOUGH,
            purchasePrice == null ? null : 4,
            TradePrice.of(salePrice, null),
            salePrice == null ? null : ENOUGH,
            null,
            salePrice == null ? null : 3,
            NOW));
    return this;
  }

  /**
   * Adds a ship every later request flies with, whatever its ship list.
   *
   * @param scu its hold
   * @param capital its cash, or {@code null} for enough
   * @return this world
   */
  public RouteWorld ship(int scu, @Nullable Long capital) {
    UUID type = new UUID(scu, ships.size());
    ships.add(
        new FlyingShip(
            new RouteShip(type, scu, capital, true, List.of()),
            null,
            hold(scu),
            TestDrives.known(TestDrives.TS_2),
            null,
            null));
    return this;
  }

  /**
   * Takes the known quantum drive from every ship.
   *
   * @return this world
   */
  public RouteWorld withoutDrives() {
    ships.replaceAll(ship -> {
      RouteShip known = ship.ship();
      RouteShip slow =
          new RouteShip(
              known.shipTypeId(),
              known.plannedScu(),
              known.startingCapital(),
              false,
              known.containerSizes());
      return new FlyingShip(
          slow, ship.hangarShipId(), ship.hold(), null, ship.size(), ship.loadout());
    });
    return this;
  }

  /** Makes a hold of a known size whose box sizes nothing states. */
  static ShipHold hold(int scu) {
    return ShipHold.of(new RouteShipValues(scu, List.of(), false, null));
  }

  /**
   * Asks for a route with maximum profit.
   *
   * @param maxStops the most stops
   * @param roundTrip whether it returns to its start
   * @return the request
   */
  public static RouteRequest request(int maxStops, boolean roundTrip) {
    return request(maxStops, roundTrip, 0);
  }

  /**
   * Asks for maximum profit with a safety margin.
   *
   * @param maxStops the most stops
   * @param roundTrip whether to return to the start
   * @param margin the safety margin in percent
   * @return the request
   */
  @NotNull
  public static RouteRequest request(int maxStops, boolean roundTrip, int margin) {
    return new RouteRequest(
        List.of(new RouteShipEntry(UUID.randomUUID(), null, null, null, 0, null, null, null)),
        maxStops,
        roundTrip,
        null,
        null,
        RouteObjective.MAX_PROFIT,
        null,
        null,
        RoutePlaceFilters.DEFAULT,
        Set.of(),
        Set.of(),
        RouteCommodityFilters.DEFAULT,
        RouteOfferFilters.DEFAULT,
        RouteAvoidances.DEFAULT,
        null,
        null,
        margin);
  }

  /**
   * Returns this world as route data.
   *
   * @return the data
   */
  public RouteData data() {
    return new RouteData(
        new RouteCatalogue(
            Set.of(), terminals, Set.of(), commodities, RouteQueries.LOADING, prices),
        StarmapGeometry.of(places.build(), new TravelTimes(10, 300)),
        PRICE_RULES,
        new RouteRatings(ratings),
        "v" + prices.size(),
        Instant.EPOCH);
  }

  /**
   * Builds the resolver of requests in this world.
   *
   * @param properties the settings
   * @return the resolver
   */
  public RouteRequestResolver resolver(TradeRouteProperties properties) {
    return resolver(properties, fleet());
  }

  /**
   * Makes a resolver of ship lists that always answers with this world's ships; entries with frozen
   * values fly with those and their own cash.
   *
   * @return the resolver, a mock
   */
  public RouteShipResolver fleet() {
    RouteShipResolver fleet = mock(RouteShipResolver.class);
    lenient()
        .when(fleet.resolve(any(), any(), any()))
        .thenAnswer(call -> flying(call.getArgument(0)));
    return fleet;
  }

  private List<FlyingShip> flying(List<RouteShipEntry> entries) {
    return entries.stream().allMatch(entry -> entry.values() != null)
        ? entries.stream().map(RouteWorld::frozen).toList()
        : List.copyOf(ships);
  }

  private static FlyingShip frozen(RouteShipEntry entry) {
    return new FlyingShip(
        new RouteShip(
            entry.shipTypeId(),
            entry.values().scu() - entry.reservedScu(),
            entry.startingCapital(),
            true,
            List.of()),
        null,
        ShipHold.of(entry.values()),
        TestDrives.known(TestDrives.TS_2),
        null,
        null);
  }

  /**
   * Makes a resolver of ship lists that refuses every list for a ship without room for cargo.
   *
   * @param ship the hangar ship, the member's own
   * @return the resolver, a mock
   */
  public static RouteShipResolver fleetWithoutRoom(UUID ship) {
    RouteShipResolver fleet = mock(RouteShipResolver.class);
    when(fleet.resolve(any(), any(), any()))
        .thenThrow(
            TradeRouteProblemException.ship(
                TradeRouteProblemCode.TRADE_ROUTE_SHIP_NO_CARGO, "no room", 0));
    when(fleet.ownedShips(any(), any())).thenReturn(Set.of(ship));
    when(fleet.shipsWithoutRoom(any(), any())).thenReturn(Set.of(ship));
    return fleet;
  }

  /**
   * Builds the resolver of requests in this world with ships of the test's own.
   *
   * @param properties the settings
   * @param fleet resolves the ship lists
   * @return the resolver
   */
  public RouteRequestResolver resolver(TradeRouteProperties properties, RouteShipResolver fleet) {
    RouteData data = data();
    MemberStopOverheadsService overheads = mock(MemberStopOverheadsService.class);
    when(overheads.effective(any()))
        .thenReturn(new RouteStopTimes(new KindMinutes(5, 5, 5, 5), new KindMinutes(1, 1, 1, 1)));
    lenient().when(overheads.withDefaults(any())).thenAnswer(call -> call.getArgument(0));
    TradeCatalogueReader catalogue = mock(TradeCatalogueReader.class);
    return new RouteRequestResolver(
        () -> data,
        fleet,
        new RouteReferenceResolver(catalogue),
        new RouteReachability(catalogue),
        overheads,
        properties,
        Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Override
  public Map<UUID, TradeTerminalLabel> terminalLabels(Set<UUID> ids) {
    return ids.stream()
        .collect(
            Collectors.toMap(
                Function.identity(),
                id -> new TradeTerminalLabel(names.get(id), null, null, null)));
  }

  @Override
  public Map<UUID, UUID> visibleBodies(Set<UUID> ids) {
    return Map.of();
  }

  @Override
  public Map<UUID, String> commodityNames(Set<UUID> ids) {
    return ids.stream().collect(Collectors.toMap(Function.identity(), names::get));
  }

  @Override
  public Map<UUID, TradeMapLabel> visibleMapObjects(Set<UUID> ids) {
    return Map.of();
  }
}
