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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpConnection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpGateway;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LandingPadSize;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCommodityFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobLoadout;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteMark;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteObjective;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteOfferFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RoutePlaceFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RoutePacking;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQueries;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.StopOverheads;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.Avoidances;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelConditions;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.Setter;
import lombok.experimental.Accessors;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** What makes two requests equal for the result cache (REQ-TRADE-040). */
class RouteFingerprintTest {

  private static final UUID TERMINAL = new UUID(0, 1);
  private static final RouteQuery QUERY = RouteQueries.with(RouteObjective.MAX_PROFIT);
  private static final TravelConditions TRAVEL =
      new TravelConditions(List.of(TestDrives.TS_2), Avoidances.NONE, LandingPadSize.L);
  private static final RouteJobShip MINE =
      new RouteJobShip(
          TERMINAL,
          UUID.randomUUID(),
          96,
          new RouteShipValues(96, List.of(), false, null),
          new RouteJobLoadout(TERMINAL, true, List.of()));
  private static final RouteJobShip YOURS =
      new RouteJobShip(
          TERMINAL, UUID.randomUUID(), 96, new RouteShipValues(100, List.of(), false, null), null);

  @Test
  @DisplayName("two members with equal effective inputs have equal fingerprints")
  void nothingThatTellsWhoseRequestItIsCounts() {
    String mine = digest(QUERY, TRAVEL, "v1", MINE);

    assertThat(digest(QUERY, TRAVEL, "v1", YOURS)).isEqualTo(mine);
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("changedInputs")
  @DisplayName("every effective input changes the fingerprint")
  void everyInputCounts(String input, RouteQuery query, TravelConditions travel) {
    assertThat(digest(query, travel, "v1", MINE))
        .as(input)
        .isNotEqualTo(digest(QUERY, TRAVEL, "v1", MINE));
  }

  static Stream<Arguments> changedInputs() {
    RouteShip ship = QUERY.ships().getFirst();
    Avoidances system = new Avoidances(Set.of(), Set.of(TERMINAL));
    return Stream.of(
        of("ship type", ship(new RouteShip(TERMINAL, 100, null, true, List.of()))),
        of("capacity", ship(new RouteShip(ship.shipTypeId(), 99, null, true, List.of()))),
        of("capital", ship(new RouteShip(ship.shipTypeId(), 100, 5L, true, List.of()))),
        of("box sizes", ship(new RouteShip(ship.shipTypeId(), 100, null, true, List.of(8)))),
        of(
            "dock",
            ship(
                new RouteShip(
                    ship.shipTypeId(),
                    100,
                    null,
                    true,
                    List.of(),
                    new RoutePacking(RoutePacking.Hold.CURRENT, false, null, List.of())))),
        of(
            "grids",
            ship(
                new RouteShip(
                    ship.shipTypeId(),
                    100,
                    null,
                    true,
                    List.of(),
                    new RoutePacking(
                        RoutePacking.Hold.CURRENT,
                        null,
                        null,
                        List.of(new RoutePacking.Grid(100, List.of(8))))))),
        of("ship count", new Change().ships(List.of(ship, ship)).query()),
        of("stops", new Change().maxStops(4).query()),
        of("round trip", new Change().roundTrip(true).query()),
        of("start", new Change().start(TERMINAL).query()),
        of("end", new Change().end(TERMINAL).query()),
        of("objective", RouteQueries.with(RouteObjective.PROFIT_PER_HOUR)),
        of("time limit", new Change().timeLimit(Duration.ofMinutes(9)).query()),
        of("minimum profit", new Change().minimumProfit(9L).query()),
        of("places", new Change().places(refuellingOnly()).query()),
        of("forced terminals", QUERY.withForcedTerminalIds(Set.of(TERMINAL))),
        of("excluded terminals", QUERY.withExcludedTerminalIds(Set.of(TERMINAL))),
        of(
            "commodities",
            new Change()
                .commodities(RouteCommodityFilters.DEFAULT.withExcludedIds(Set.of(TERMINAL)))
                .query()),
        of(
            "distinct commodities per ship",
            new Change().commodities(QUERY.commodities().withMaxDistinctCommodities(2)).query()),
        of("danger limit", danger("4.5")),
        of("bug limit", bugs("4.5")),
        of("availability limit", offers(new RouteOfferFilters(false, null, null, 10))),
        of("overheads", new Change().overheads(overheads(3, 1)).query()),
        of("convoy surcharges", new Change().overheads(overheads(1, 3)).query()),
        of("planned runs", new Change().plannedRuns(2).query()),
        Arguments.of(
            "drive",
            QUERY,
            new TravelConditions(List.of(TestDrives.BEACON), Avoidances.NONE, LandingPadSize.L)),
        Arguments.of("avoided system", QUERY, TRAVEL.withAvoided(system)),
        Arguments.of("avoided connection", QUERY, TRAVEL.withAvoided(avoidedConnection())),
        Arguments.of("ship size", QUERY, TRAVEL.withLargestShip(LandingPadSize.XL)));
  }

  @Test
  @DisplayName("the data, the number of alternatives, the kind and the edit count as well")
  void whatIsComputedOnWhichDataCounts() {
    ResolvedRequest request = resolved(QUERY, TRAVEL, "v1", MINE);
    String search = RouteFingerprint.of(RouteJobKind.SEARCH, request, 4, null).digest();

    assertThat(
            List.of(
                RouteFingerprint.of(
                        RouteJobKind.SEARCH, resolved(QUERY, TRAVEL, "v2", MINE), 4, null)
                    .digest(),
                RouteFingerprint.of(RouteJobKind.SEARCH, request, 5, null).digest(),
                RouteFingerprint.of(RouteJobKind.REPLAN, request, 4, null).digest(),
                RouteFingerprint.of(
                        RouteJobKind.SEARCH,
                        request,
                        4,
                        new RouteMark(TERMINAL, TERMINAL, TradeSide.SALE, null))
                    .digest()))
        .doesNotContain(search)
        .doesNotHaveDuplicates();
  }

  @Test
  @DisplayName("the safety margin counts, because it changes every planned price")
  void theSafetyMarginCounts() {
    assertThat(withSafetyMargin(5))
        .isEqualTo(withSafetyMargin(5))
        .isNotEqualTo(withSafetyMargin(0));
  }

  private static String withSafetyMargin(int percent) {
    ResolvedRequest request = resolved(QUERY, TRAVEL, "v1", MINE);
    when(request.request().safetyMarginPercent()).thenReturn(percent);
    return RouteFingerprint.of(RouteJobKind.SEARCH, request, 4, null).digest();
  }

  @Test
  @DisplayName("a stand-in for the drive or the hold counts, because the route tells the estimate")
  void aShipThatMakesTheRouteAnEstimateCounts() {
    String known = digest(QUERY, TRAVEL, "v1", MINE);

    assertThat(digest(QUERY, TRAVEL, "v1", ship(new RouteShipValues(96, List.of(), true, null))))
        .isNotEqualTo(known)
        .isEqualTo(
            digest(
                QUERY,
                TRAVEL,
                "v1",
                ship(
                    new RouteShipValues(
                        96,
                        List.of(),
                        false,
                        new RouteShipDrive(
                            TERMINAL,
                            DriveSource.LOADOUT,
                            false,
                            Set.of(DriveEstimate.STALE_LOADOUT_ENTRY),
                            TestDrives.TS_2,
                            null)))));
  }

  private static RouteJobShip ship(RouteShipValues values) {
    return new RouteJobShip(TERMINAL, null, 96, values, null);
  }

  @Test
  @DisplayName("the time of the prices counts, because a result names it")
  void theTimeOfThePricesCountsBecauseAResultNamesIt() {
    assertThat(syncedAt(Instant.EPOCH))
        .isEqualTo(syncedAt(Instant.EPOCH))
        .isNotEqualTo(syncedAt(Instant.EPOCH.plusSeconds(3_600)))
        .isNotEqualTo(syncedAt(null));
  }

  private static String syncedAt(@Nullable Instant time) {
    ResolvedRequest request = resolved(QUERY, TRAVEL, "v1", MINE);
    when(request.data().pricesSyncedAt()).thenReturn(time);
    return RouteFingerprint.of(RouteJobKind.SEARCH, request, 4, null).digest();
  }

  @Test
  @DisplayName("equal limits written with another number of decimals are equal")
  void trailingZerosOfALimitDoNotCount() {
    assertThat(digest(danger("4.50"), TRAVEL, "v1", MINE))
        .isEqualTo(digest(danger("4.5"), TRAVEL, "v1", MINE));
    assertThat(digest(bugs("3.0"), TRAVEL, "v1", MINE))
        .isEqualTo(digest(bugs("3"), TRAVEL, "v1", MINE));
  }

  @Test
  @DisplayName("an absent danger or bug limit equals the filters of a fresh form")
  void anAbsentLimitIsAFreshFormsLimit() {
    assertThat(digest(offers(null), TRAVEL, "v1", MINE))
        .isEqualTo(
            digest(offers(new RouteOfferFilters(false, null, null, null)), TRAVEL, "v1", MINE));
  }

  @Test
  @DisplayName("ships with the same drives in another order fly the same legs")
  void theOrderOfTheDrivesDoesNotCount() {
    assertThat(digest(QUERY, drives(TestDrives.TS_2, TestDrives.BEACON), "v1", MINE))
        .isEqualTo(digest(QUERY, drives(TestDrives.BEACON, TestDrives.TS_2), "v1", MINE));
  }

  private static TravelConditions drives(QuantumDrive... drives) {
    return new TravelConditions(List.of(drives), Avoidances.NONE, LandingPadSize.L);
  }

  private static Arguments of(String input, RouteQuery query) {
    return Arguments.of(input, query, TRAVEL);
  }

  private static RouteQuery ship(RouteShip ship) {
    return new Change().ships(List.of(ship)).query();
  }

  private static RouteQuery danger(String limit) {
    return offers(new RouteOfferFilters(false, new BigDecimal(limit), null, null));
  }

  private static RouteQuery bugs(String limit) {
    return offers(new RouteOfferFilters(false, null, new BigDecimal(limit), null));
  }

  private static RouteQuery offers(@Nullable RouteOfferFilters filters) {
    return new Change().offers(filters == null ? RouteOfferFilters.DEFAULT : filters).query();
  }

  private static RoutePlaceFilters refuellingOnly() {
    return new RoutePlaceFilters(null, null, null, true, false, null);
  }

  private static StopOverheads overheads(int stop, int surcharge) {
    Map<LocationKind, Integer> stops = new EnumMap<>(LocationKind.class);
    Map<LocationKind, Integer> surcharges = new EnumMap<>(LocationKind.class);
    for (LocationKind kind : LocationKind.values()) {
      stops.put(kind, stop);
      surcharges.put(kind, surcharge);
    }
    return new StopOverheads(stops, surcharges);
  }

  private static Avoidances avoidedConnection() {
    return new Avoidances(
        Set.of(
            new JumpConnection(
                new JumpGateway(new UUID(4, 1), "Nyx Gateway", new UUID(5, 1), "Stanton"),
                new JumpGateway(new UUID(4, 2), "Stanton Gateway", new UUID(5, 2), "Nyx"))),
        Set.of());
  }

  private static String digest(
      RouteQuery query, TravelConditions travel, String version, RouteJobShip ship) {
    return RouteFingerprint.of(RouteJobKind.SEARCH, resolved(query, travel, version, ship), 4, null)
        .digest();
  }

  private static ResolvedRequest resolved(
      RouteQuery query, TravelConditions travel, String version, RouteJobShip ship) {
    RouteData data = mock(RouteData.class);
    when(data.version()).thenReturn(version);
    return new ResolvedRequest(
        mock(RouteRequest.class),
        query,
        Set.of(),
        data,
        mock(RouteSnapshot.class),
        travel,
        List.of(ship),
        0);
  }

  /** The query of these tests with some values changed. */
  @Setter
  @Accessors(fluent = true)
  private static final class Change {

    private List<RouteShip> ships = QUERY.ships();
    private int maxStops = QUERY.maxStops();
    private boolean roundTrip = QUERY.roundTrip();
    private @Nullable UUID start = QUERY.startTerminalId();
    private @Nullable UUID end = QUERY.endTerminalId();
    private @Nullable Duration timeLimit = QUERY.timeLimit();
    private @Nullable Long minimumProfit = QUERY.minimumProfit();
    private RoutePlaceFilters places = QUERY.places();
    private RouteCommodityFilters commodities = QUERY.commodities();
    private RouteOfferFilters offers = QUERY.offers();
    private StopOverheads overheads = QUERY.overheads();
    private int plannedRuns = QUERY.plannedRuns();

    private RouteQuery query() {
      return new RouteQuery(
          ships,
          maxStops,
          roundTrip,
          start,
          end,
          QUERY.objective(),
          timeLimit,
          minimumProfit,
          places,
          QUERY.forcedTerminalIds(),
          QUERY.excludedTerminalIds(),
          Map.of(),
          commodities,
          offers,
          overheads,
          plannedRuns);
    }
  }
}
