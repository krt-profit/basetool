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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeOfferFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePrice;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceAge;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceLimits;
import de.greluc.krt.profit.basetool.backend.traderoute.api.KindMinutes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCommodityFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteObjective;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteOfferFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RoutePlaceFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteStopTimes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.UnknownRouteReference;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteCommodity;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteOffer;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQueries;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteRatings;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.StopOverheads;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.RouteAvoidances;
import de.greluc.krt.profit.basetool.backend.travel.internal.geometry.StarmapGeometry;
import de.greluc.krt.profit.basetool.backend.travel.internal.geometry.TravelFactsBuilder;
import de.greluc.krt.profit.basetool.backend.travel.internal.time.TravelTimes;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.json.JsonMapper;

/** What the current data and the limits refuse in a route request (REQ-TRADE-020 to 026). */
class RouteRequestResolverTest {

  private static final UUID MEMBER = UUID.randomUUID();
  private static final UUID SYSTEM = UUID.randomUUID();
  private static final UUID CATEGORY = UUID.randomUUID();
  private static final UUID COMMODITY = UUID.randomUUID();
  private static final List<UUID> TERMINALS = Stream.generate(UUID::randomUUID).limit(5).toList();
  private static final UUID UNKNOWN = UUID.randomUUID();
  private static final UUID WITHDRAWN = UUID.randomUUID();

  private static final Instant NOW = Instant.parse("2954-06-15T12:00:00Z");
  private static final PriceRules PRICE_RULES = new PriceRules(new TradePriceLimits(7, 15), 3, 5);

  private static final RouteCatalogue CATALOGUE =
      new RouteCatalogue(
          Set.of(SYSTEM),
          TERMINALS.stream()
              .map(id ->
                  new RouteTerminal(
                      id, SYSTEM, null, LocationKind.CITY, Set.of(), null, false, null, null))
              .collect(Collectors.toMap(RouteTerminal::id, Function.identity())),
          Set.of(CATEGORY),
          Map.of(COMMODITY, new RouteCommodity(COMMODITY, Set.of(CATEGORY), false, Set.of())),
          RouteQueries.LOADING,
          List.of(
              new TradeOfferFacts(
                  TERMINALS.getFirst(),
                  COMMODITY,
                  TradePrice.of(BigDecimal.TEN, null),
                  5L,
                  4,
                  null,
                  null,
                  null,
                  null,
                  NOW)));

  private static final RouteStopTimes OWN_TIMES =
      new RouteStopTimes(new KindMinutes(1, 2, 3, 4), new KindMinutes(5, 6, 7, 8));

  private static final RouteData DATA =
      new RouteData(
          CATALOGUE,
          StarmapGeometry.of(new TravelFactsBuilder().build(), new TravelTimes(10, 300)),
          PRICE_RULES,
          RouteRatings.NONE,
          "version",
          Instant.EPOCH);

  private final RouteShipResolver ships = mock(RouteShipResolver.class);
  private final MemberStopOverheadsService overheads = mock(MemberStopOverheadsService.class);
  private final TradeCatalogueReader catalogue = mock(TradeCatalogueReader.class);
  private final Clock clock = mock(Clock.class);

  @BeforeEach
  void setUp() {
    lenient().when(ships.resolve(any(), any(), any())).thenReturn(List.of(ship(true)));
    lenient().when(overheads.effective(MEMBER)).thenReturn(OWN_TIMES);
    lenient().when(clock.instant()).thenReturn(NOW);
  }

  @Test
  @DisplayName("a request of only a ship list becomes a fresh form's query")
  void aFreshFormBecomesAQuery() {
    RouteQuery query = resolver(10).resolve(new Draft().build(), MEMBER).query();

    assertThat(query.ships()).containsExactly(ship(true).ship());
    assertThat(query.maxStops()).isEqualTo(3);
    assertThat(query.objective()).isEqualTo(RouteObjective.PROFIT_PER_HOUR);
    assertThat(query.timeLimit()).isNull();
    assertThat(query.namedTerminalIds()).isEmpty();
  }

  @Test
  @DisplayName("a ship list without a known drive becomes a query for maximum profit")
  void aFreshFormWithoutADriveOptimisesTheProfit() {
    lenient().when(ships.resolve(any(), any(), any())).thenReturn(List.of(ship(true), ship(false)));

    assertThat(resolver(10).resolve(new Draft().build(), MEMBER).query().objective())
        .isEqualTo(RouteObjective.MAX_PROFIT);
  }

  @Test
  @DisplayName("the planned runs reach the query, one when left out")
  void thePlannedRunsReachTheQuery() {
    assertThat(resolver(10).resolve(new Draft().build(), MEMBER).query().plannedRuns()).isOne();
    assertThat(
            resolver(10).resolve(new Draft().plannedRuns(3).build(), MEMBER).query().plannedRuns())
        .isEqualTo(3);
  }

  @Test
  @DisplayName("the offers are planned with the request's safety margin, a fresh form's 5 percent")
  void theOffersArePlannedWithTheSafetyMargin() {
    assertThat(resolver(10).resolve(new Draft().build(), MEMBER).snapshot().offers())
        .singleElement()
        .returns(1_000L, RouteOffer::price)
        .returns(1_050L, RouteOffer::cautiousPrice);
    assertThat(
            resolver(10).resolve(new Draft().safetyMargin(0).build(), MEMBER).snapshot().offers())
        .singleElement()
        .returns(1_000L, RouteOffer::cautiousPrice);
  }

  @Test
  @DisplayName("an avoided system that does not exist is left out and counted")
  void aVanishedAvoidanceIsCounted() {
    RouteAvoidances avoided = new RouteAvoidances(Set.of(), Set.of(SYSTEM, UNKNOWN));

    ResolvedRequest resolved = resolver(10).resolve(new Draft().avoided(avoided).build(), MEMBER);

    assertThat(resolved.vanished()).isEqualTo(1);
    assertThat(resolved.request().avoided())
        .isEqualTo(new RouteAvoidances(Set.of(), Set.of(SYSTEM)));
  }

  @Test
  @DisplayName("the query computes with the stop overheads of the member who asks")
  void theQueryTakesTheMembersOverheads() {
    assertThat(resolver(10).resolve(new Draft().build(), MEMBER).query().overheads())
        .isEqualTo(StopOverheads.of(OWN_TIMES.stopOverheads(), OWN_TIMES.convoySurcharges()));
  }

  @Test
  @DisplayName("stop times of the request count instead of the member's own")
  void theQueryTakesTheRequestsStopTimes() {
    RouteStopTimes asked = new RouteStopTimes(new KindMinutes(9, null, null, null), null);
    KindMinutes overheadsWithDefaults = new KindMinutes(9, 5, 10, 5);
    KindMinutes surcharges = new KindMinutes(1, 1, 2, 1);
    when(overheads.withDefaults(asked))
        .thenReturn(new RouteStopTimes(overheadsWithDefaults, surcharges));

    ResolvedRequest resolved = resolver(10).resolve(new Draft().stopTimes(asked).build(), MEMBER);

    assertThat(resolved.query().overheads())
        .isEqualTo(StopOverheads.of(overheadsWithDefaults, surcharges));
    assertThat(resolved.request().stopTimes()).isEqualTo(asked);
  }

  @Test
  @DisplayName("the answer carries the data version it was checked against")
  void theAnswerCarriesItsDataVersion() {
    assertThat(resolver(10).resolve(new Draft().build(), MEMBER).data()).isSameAs(DATA);
  }

  @Test
  @DisplayName("the prices are judged when the request is made, not when the data was read")
  void thePricesAreJudgedAtTheTimeOfTheRequest() {
    assertThat(offerAges()).containsExactly(TradePriceAge.FRESH);

    when(clock.instant()).thenReturn(NOW.plus(Duration.ofDays(8)));
    assertThat(offerAges()).containsExactly(TradePriceAge.STALE);

    when(clock.instant()).thenReturn(NOW.plus(Duration.ofDays(16)));
    assertThat(offerAges()).isEmpty();
  }

  private List<TradePriceAge> offerAges() {
    return resolver(10).resolve(new Draft().build(), MEMBER).snapshot().offers().stream()
        .map(RouteOffer::age)
        .toList();
  }

  @Test
  @DisplayName("a search limit below a fresh form's stops caps them")
  void aLowSearchLimitCapsTheDefaultStops() {
    assertThat(resolver(2).resolve(new Draft().build(), MEMBER).query().maxStops()).isEqualTo(2);
  }

  @Test
  @DisplayName("stops up to the search limit are planned, more are refused by name")
  void stopsAboveTheSearchLimitAreRefused() {
    Draft draft = new Draft();
    draft.maxStops = 5;
    assertThat(resolver(5).resolve(draft.build(), MEMBER).query().maxStops()).isEqualTo(5);

    assertThatThrownBy(() -> resolver(4).resolve(draft.build(), MEMBER))
        .satisfies(thrown -> hasCode(thrown, "TRADE_ROUTE_N_ABOVE_SEARCH_LIMIT"));
  }

  @ParameterizedTest(name = "{1}")
  @MethodSource("requestsWithAnUnknownId")
  @DisplayName("an id that names nothing is refused with its place, whichever list holds it")
  void anUnknownIdIsRefused(String messageKey, String pointer, Draft draft) {
    RouteRequest request = draft.build();

    assertThatThrownBy(() -> resolver(10).resolve(request, MEMBER))
        .hasMessage(messageKey)
        .satisfies(thrown -> hasCode(thrown, "TRADE_ROUTE_UNKNOWN_REFERENCE"))
        .satisfies(thrown -> names(thrown, pointer, UNKNOWN));
    assertThat(JsonMapper.shared().valueToTree(request).at(pointer).toString())
        .contains(UNKNOWN.toString());
  }

  @Test
  @DisplayName("of several unknown ids the first of the request is named")
  void theFirstUnknownIdIsNamed() {
    UUID later = UUID.randomUUID();
    Set<UUID> forced = new LinkedHashSet<>(List.of(TERMINALS.getFirst(), UNKNOWN, later));
    Draft draft = new Draft().forced(forced).excluded(Set.of(later));

    assertThatThrownBy(() -> resolver(10).resolve(draft.build(), MEMBER))
        .satisfies(thrown -> names(thrown, "/forcedTerminalIds", UNKNOWN));
  }

  @Test
  @DisplayName("an exclusion the catalogue knows but no longer offers is ignored")
  void aWithdrawnExclusionIsIgnored() {
    Set<UUID> withdrawn = Set.of(WITHDRAWN);
    when(catalogue.knownTerminalIds(withdrawn)).thenReturn(withdrawn);
    when(catalogue.knownCommodityIds(withdrawn)).thenReturn(withdrawn);
    Draft draft =
        new Draft()
            .forced(withdrawn)
            .excluded(Set.of(WITHDRAWN, TERMINALS.getFirst()))
            .commodities(
                new RouteCommodityFilters(
                    Set.of(), Set.of(), Set.of(WITHDRAWN, COMMODITY), true, false, 1));

    RouteQuery query = resolver(10).resolve(draft.build(), MEMBER).query();

    assertThat(query.forcedTerminalIds()).isEmpty();
    assertThat(query.excludedTerminalIds()).containsExactly(TERMINALS.getFirst());
    assertThat(query.commodities())
        .isEqualTo(
            new RouteCommodityFilters(Set.of(), Set.of(), Set.of(COMMODITY), true, false, 1));
  }

  @Test
  @DisplayName("a terminal or commodity the catalogue no longer offers cannot be asked for")
  void aWithdrawnIdCannotBeAskedFor() {
    Set<UUID> withdrawn = Set.of(WITHDRAWN);
    lenient().when(catalogue.knownTerminalIds(any())).thenReturn(withdrawn);
    lenient().when(catalogue.knownCommodityIds(any())).thenReturn(withdrawn);
    RouteCommodityFilters only =
        new RouteCommodityFilters(Set.of(), withdrawn, Set.of(), false, false, 0);

    for (Draft draft :
        List.of(
            new Draft().start(WITHDRAWN),
            new Draft().forced(withdrawn),
            new Draft().commodities(only))) {
      assertThatThrownBy(() -> resolver(10).resolve(draft.build(), MEMBER))
          .satisfies(thrown -> hasCode(thrown, "TRADE_ROUTE_UNKNOWN_REFERENCE"));
    }
  }

  static Stream<Arguments> requestsWithAnUnknownId() {
    Set<UUID> none = Set.of();
    Set<UUID> unknown = Set.of(UNKNOWN);
    String terminal = "error.traderoute.unknown.terminal";
    String commodity = "error.traderoute.unknown.commodity";
    return Stream.of(
        Arguments.of(terminal, "/startTerminalId", new Draft().start(UNKNOWN)),
        Arguments.of(terminal, "/endTerminalId", new Draft().end(UNKNOWN)),
        Arguments.of(terminal, "/forcedTerminalIds", new Draft().forced(unknown)),
        Arguments.of(terminal, "/excludedTerminalIds", new Draft().excluded(unknown)),
        Arguments.of(
            "error.traderoute.unknown.starSystem",
            "/places/starSystemIds",
            new Draft().systems(unknown)),
        Arguments.of(
            "error.traderoute.unknown.category",
            "/commodities/categoryIds",
            new Draft()
                .commodities(new RouteCommodityFilters(unknown, none, none, false, false, 0))),
        Arguments.of(
            commodity,
            "/commodities/includedIds",
            new Draft()
                .commodities(new RouteCommodityFilters(none, unknown, none, false, false, 0))),
        Arguments.of(
            commodity,
            "/commodities/excludedIds",
            new Draft()
                .commodities(new RouteCommodityFilters(none, none, unknown, false, false, 0))));
  }

  @Test
  @DisplayName("known ids reach the query")
  void knownIdsReachTheQuery() {
    RouteCommodityFilters commodities =
        new RouteCommodityFilters(
            Set.of(CATEGORY), Set.of(COMMODITY), Set.of(COMMODITY), true, true, 2);
    RouteQuery query =
        resolver(10)
            .resolve(
                new Draft()
                    .systems(Set.of(SYSTEM))
                    .commodities(commodities)
                    .excluded(Set.of(TERMINALS.getLast()))
                    .build(),
                MEMBER)
            .query();

    assertThat(query.places().starSystemIds()).containsExactly(SYSTEM);
    assertThat(query.commodities()).isEqualTo(commodities);
    assertThat(query.excludedTerminalIds()).containsExactly(TERMINALS.getLast());
  }

  @Test
  @DisplayName("forced terminals plus start and end fit the stops, each terminal counted once")
  void namedTerminalsMustFitTheStops() {
    Draft fits =
        new Draft()
            .start(TERMINALS.get(0))
            .end(TERMINALS.get(1))
            .forced(Set.of(TERMINALS.get(0), TERMINALS.get(2)));
    assertThat(resolver(10).resolve(fits.build(), MEMBER).query().namedTerminalIds()).hasSize(3);

    Draft tooMany = fits.forced(Set.of(TERMINALS.get(2), TERMINALS.get(3)));
    refuses(tooMany, "TRADE_ROUTE_TOO_MANY_TERMINALS");
  }

  @Test
  @DisplayName("a terminal both forced and excluded is only excluded")
  void anExclusionDropsAForcedTerminal() {
    Set<UUID> both = Set.of(TERMINALS.getFirst());
    RouteQuery query =
        resolver(10).resolve(new Draft().forced(both).excluded(both).build(), MEMBER).query();

    assertThat(query.forcedTerminalIds()).isEmpty();
    assertThat(query.excludedTerminalIds()).isEqualTo(both);
  }

  @Test
  @DisplayName("an excluded start or end is refused")
  void anExcludedEndIsRefused() {
    UUID terminal = TERMINALS.getFirst();
    String code = "TRADE_ROUTE_END_EXCLUDED";

    refuses(new Draft().start(terminal).excluded(Set.of(terminal)), code);
    refuses(new Draft().end(terminal).excluded(Set.of(terminal)), code);
  }

  @Test
  @DisplayName(
      "while a ship has no known drive only maximum profit without a time limit is planned")
  void anUnknownDriveDisablesTheTimes() {
    lenient().when(ships.resolve(any(), any(), any())).thenReturn(List.of(ship(true), ship(false)));
    String code = "TRADE_ROUTE_DRIVE_UNKNOWN";

    refuses(new Draft().objective(RouteObjective.PROFIT_PER_HOUR, null, null), code);
    refuses(new Draft().objective(RouteObjective.FASTEST, null, 1L), code);
    refuses(new Draft().objective(RouteObjective.MAX_PROFIT, 90, null), code);
    Draft profit = new Draft().objective(RouteObjective.MAX_PROFIT, null, null);
    assertThat(resolver(10).resolve(profit.build(), MEMBER).query().ships()).hasSize(2);
  }

  @Test
  @DisplayName("the objective's bounds reach the query")
  void theBoundsReachTheQuery() {
    Draft limited = new Draft().objective(RouteObjective.MAX_PROFIT, 90, null);
    Draft fastest = new Draft().objective(RouteObjective.FASTEST, null, 250_000L);

    assertThat(resolver(10).resolve(limited.build(), MEMBER).query().timeLimit())
        .isEqualTo(Duration.ofMinutes(90));
    assertThat(resolver(10).resolve(fastest.build(), MEMBER).query().minimumProfit())
        .isEqualTo(250_000L);
  }

  private void refuses(Draft draft, String code) {
    assertThatThrownBy(() -> resolver(10).resolve(draft.build(), MEMBER))
        .satisfies(thrown -> hasCode(thrown, code));
  }

  private RouteRequestResolver resolver(int searchLimit) {
    return new RouteRequestResolver(
        () -> DATA,
        ships,
        new RouteReferenceResolver(catalogue),
        new RouteReachability(catalogue),
        overheads,
        TradeRouteSettings.withSearchLimit(searchLimit),
        clock);
  }

  private static void hasCode(Throwable thrown, String code) {
    assertThat(thrown)
        .isInstanceOfSatisfying(
            TradeRouteProblemException.class,
            problem ->
                assertThat(problem.getProblemCode())
                    .isEqualTo(TradeRouteProblemCode.valueOf(code)));
  }

  private static void names(Throwable thrown, String pointer, UUID id) {
    assertThat(thrown)
        .isInstanceOfSatisfying(
            TradeRouteProblemException.class,
            problem ->
                assertThat(problem.getUnknownReference())
                    .isEqualTo(new UnknownRouteReference(pointer, id)));
  }

  private static FlyingShip ship(boolean driveKnown) {
    return new FlyingShip(
        new RouteShip(CATEGORY, 100, null, driveKnown, List.of()),
        null,
        RouteWorld.hold(100),
        driveKnown ? TestDrives.known(TestDrives.TS_2) : null,
        null,
        null);
  }

  /** A request in the making; what a test does not set is a fresh form's. */
  static final class Draft {

    private @Nullable Integer maxStops;
    private @Nullable UUID start;
    private @Nullable UUID end;
    private @Nullable RouteObjective objective;
    private @Nullable Integer timeLimit;
    private @Nullable Long minimumProfit;
    private RoutePlaceFilters places = RoutePlaceFilters.DEFAULT;
    private Set<UUID> forced = Set.of();
    private Set<UUID> excluded = Set.of();
    private RouteCommodityFilters commodities = RouteCommodityFilters.DEFAULT;
    private RouteOfferFilters offers = RouteOfferFilters.DEFAULT;
    private RouteAvoidances avoided = RouteAvoidances.DEFAULT;
    private @Nullable Integer plannedRuns;
    private @Nullable RouteStopTimes stopTimes;
    private @Nullable Integer safetyMargin;

    Draft start(UUID terminal) {
      start = terminal;
      return this;
    }

    Draft end(UUID terminal) {
      end = terminal;
      return this;
    }

    Draft forced(Set<UUID> terminals) {
      forced = terminals;
      return this;
    }

    Draft excluded(Set<UUID> terminals) {
      excluded = terminals;
      return this;
    }

    Draft systems(Set<UUID> systems) {
      RoutePlaceFilters fresh = RoutePlaceFilters.DEFAULT;
      places =
          new RoutePlaceFilters(
              systems,
              fresh.locationKinds(),
              fresh.loadingModes(),
              false,
              false,
              fresh.monitoring());
      return this;
    }

    Draft commodities(RouteCommodityFilters filters) {
      commodities = filters;
      return this;
    }

    Draft objective(
        RouteObjective chosen, @Nullable Integer limitMinutes, @Nullable Long leastProfit) {
      objective = chosen;
      timeLimit = limitMinutes;
      minimumProfit = leastProfit;
      return this;
    }

    Draft offers(RouteOfferFilters filters) {
      offers = filters;
      return this;
    }

    Draft avoided(RouteAvoidances places) {
      avoided = places;
      return this;
    }

    Draft stopTimes(RouteStopTimes times) {
      stopTimes = times;
      return this;
    }

    Draft plannedRuns(int runs) {
      plannedRuns = runs;
      return this;
    }

    Draft safetyMargin(int percent) {
      safetyMargin = percent;
      return this;
    }

    RouteRequest build() {
      return new RouteRequest(
          List.of(new RouteShipEntry(UUID.randomUUID(), null, null, null, 0, null, null, null)),
          maxStops,
          false,
          start,
          end,
          objective,
          timeLimit,
          minimumProfit,
          places,
          forced,
          excluded,
          commodities,
          offers,
          avoided,
          plannedRuns,
          stopTimes,
          safetyMargin);
    }

    @Override
    public String toString() {
      return "request";
    }
  }
}
