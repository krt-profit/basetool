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
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpEdge;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpGateway;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeCatalogueLabels;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeMapLabel;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceAge;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeTerminalLabel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.CautiousEarnings;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingAggregate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteObjective;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteOfferFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopEstimate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopViolation;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeLoadingAdvice;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeLoadingConcern;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteDetour;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteLeg;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteLegPoint;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteLegSection;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteLot;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteShare;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteTunnel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteOffer;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQueries;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteRatings;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.BoxMix;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.LoadingJob;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.PlannedStop;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.RouteLot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.RoutePlan;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.ShipHandling;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.ShipResult;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.TradeLine;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.ClosedTunnel;
import de.greluc.krt.profit.basetool.backend.travel.api.ClosureReason;
import de.greluc.krt.profit.basetool.backend.travel.api.Detour;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import de.greluc.krt.profit.basetool.backend.travel.api.PathPoint;
import de.greluc.krt.profit.basetool.backend.travel.api.PathSection;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelConditions;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGap;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGeometry;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelLeg;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** What the channels show of a route the engine found. */
class RouteDescriberTest {

  private static final UUID MINE = new UUID(0, 1);
  private static final UUID PLACE = new UUID(6, 1);
  private static final UUID CITY = new UUID(0, 2);
  private static final UUID ORE = new UUID(0, 9);
  private static final UUID MOON = new UUID(1, 1);
  private static final UUID GATEWAY = new UUID(1, 2);
  private static final UUID HIDDEN = new UUID(1, 3);
  private static final int SURCHARGE = 30;
  private static final Instant REPORTED = Instant.parse("2954-06-01T10:00:00Z");
  private static final RouteRequest ASKED =
      new RouteRequestResolverTest.Draft()
          .excluded(Set.of(MINE))
          .offers(new RouteOfferFilters(false, BigDecimal.ONE, BigDecimal.ONE, null))
          .build();

  private final TradeCatalogueLabels labels = mock(TradeCatalogueLabels.class);
  private final RouteDescriber describer = new RouteDescriber(labels);

  @BeforeEach
  void setUp() {
    when(labels.terminalLabels(Set.of(MINE, CITY)))
        .thenReturn(
            Map.of(
                MINE, new TradeTerminalLabel("Mine desk", "Mine", "Aberdeen", "Stanton"),
                CITY, new TradeTerminalLabel("City desk", null, null, "Pyro")));
    when(labels.visibleBodies(Set.of(MINE, CITY))).thenReturn(Map.of(MINE, MOON));
    when(labels.commodityNames(Set.of(ORE))).thenReturn(Map.of(ORE, "Ore"));
    when(labels.visibleMapObjects(Set.of(GATEWAY, HIDDEN)))
        .thenReturn(Map.of(GATEWAY, new TradeMapLabel("Gateway", "Tor")));
  }

  @Test
  void aRouteIsShownInAuecWithItsNamesAndLots() {
    TradeRoute route = describe(3_600.0);

    assertThat(route.title()).isEqualTo("Mine → City desk");
    assertThat(route.profit()).isEqualTo("9990.00");
    assertThat(route.seconds()).isEqualTo(3_600.0 + 60 + SURCHARGE);
    assertThat(route.profitPerHour()).isEqualTo("9746.34");
    assertThat(route.capital()).isEqualTo("10.00");
    assertThat(route.revenue()).isEqualTo("10000.00");
    CautiousEarnings cautious =
        new CautiousEarnings(
            new BigDecimal("8980.00"), new BigDecimal("9000.00"), new BigDecimal("8760.98"));
    assertThat(route.cautious()).isEqualTo(cautious);
    assertThat(route.ships()).extracting(TradeRouteShare::cautious).containsExactly(cautious);
    assertThat(route.runsCovered()).isEqualTo(5);
    assertThat(route.oldestPriceAt()).isEqualTo(REPORTED);
    assertThat(route.missingForcedTerminalIds()).isEmpty();
    assertThat(route.change()).isNull();
    assertThat(route.ships())
        .extracting(TradeRouteShare::profit)
        .containsExactly(new BigDecimal("9990.00"));
    TradeRouteStop first = route.stops().getFirst();
    assertThat(first.bodyName()).isEqualTo("Aberdeen");
    assertThat(first.loadingAdvice())
        .containsExactly(
            new TradeLoadingAdvice(1, ORE, TradeLoadingConcern.BOXES_UNKNOWN, null, null));
    assertThat(first.bodyId()).isEqualTo(MOON);
    assertThat(route.stops().getLast().bodyId()).isNull();
    assertThat(first.violations()).containsExactly(StopViolation.EXCLUDED);
    assertThat(route.stops().getLast().violations()).isEmpty();
    assertThat(first.trades())
        .containsExactly(
            new TradeRouteTrade(
                ORE,
                "Ore",
                TradeSide.PURCHASE,
                100,
                List.of(100),
                new BigDecimal("0.10"),
                new BigDecimal("0.11"),
                new BigDecimal("0.12"),
                500,
                TradePriceAge.FRESH,
                REPORTED,
                true,
                null,
                null));
    assertThat(route.lots())
        .containsExactly(
            new TradeRouteLot(
                ORE, 0, 1, List.of(100), new BigDecimal("0.10"), new BigDecimal("100.00")));
  }

  @Test
  void aStopAndItsTradesCarryTheirRatings() {
    RatingAggregate danger = rated(RatingObject.danger(PLACE));
    RatingAggregate bugs = rated(RatingObject.bugs(CITY));
    RatingAggregate demand = rated(RatingObject.availability(CITY, ORE, TradeSide.SALE));

    TradeRoute route =
        describer
            .describe(
                List.of(route(1.0)),
                request(
                    Set.of(),
                    new RouteRatings(
                        Map.of(
                            danger.object(),
                            danger,
                            bugs.object(),
                            bugs,
                            demand.object(),
                            demand))))
            .getFirst();

    TradeRouteStop first = route.stops().getFirst();
    TradeRouteStop last = route.stops().getLast();
    assertThat(List.of(first.placeId(), last.placeId())).containsOnly(PLACE);
    assertThat(List.of(first.danger(), last.danger())).containsOnly(danger);
    assertThat(first.bugs()).isNull();
    assertThat(last.bugs()).isEqualTo(bugs);
    assertThat(first.trades().getFirst().availability()).isNull();
    assertThat(last.trades().getFirst().availability()).isEqualTo(demand);
  }

  @Test
  void aStoredRouteTakesTheRatingsOfTodayAsAComputedOneDoes() {
    RouteRatings ratings =
        new RouteRatings(
            Map.of(
                RatingObject.danger(PLACE),
                rated(RatingObject.danger(PLACE)),
                RatingObject.bugs(MINE),
                rated(RatingObject.bugs(MINE)),
                RatingObject.availability(CITY, ORE, TradeSide.SALE),
                rated(RatingObject.availability(CITY, ORE, TradeSide.SALE))));
    Map<UUID, RouteTerminal> terminals = Map.of(MINE, terminal(MINE), CITY, terminal(CITY));
    TradeRoute unrated = describe(1.0);
    TradeRoute rated =
        describer.describe(List.of(route(1.0)), request(Set.of(), ratings)).getFirst();

    TradeRoute shown = RatedRoutes.of(content(unrated), terminals, ratings);

    assertThat(rated.stops())
        .extracting(TradeRouteStop::violations)
        .containsExactly(
            Set.of(StopViolation.EXCLUDED, StopViolation.DANGER, StopViolation.BUGS),
            Set.of(StopViolation.DANGER));
    assertThat(shown.stops()).isEqualTo(rated.stops());
    assertThat(shown.withStops(unrated.stops())).isEqualTo(unrated);
    assertThat(RatedRoutes.of(content(shown), terminals, RouteRatings.NONE)).isEqualTo(unrated);
  }

  private static RouteContent content(TradeRoute route) {
    return new RouteContent(ASKED, List.of(), route, "stored");
  }

  private static RatingAggregate rated(RatingObject object) {
    return new RatingAggregate(object, BigDecimal.TWO, 3, 0, null);
  }

  @Test
  void aLegNamesItsPointsAndSectionsAndLeavesOutWhatTheMemberMayNotSee() {
    TradeRouteLeg leg = describe(100.0).legs().getFirst();

    assertThat(leg.points())
        .containsExactly(
            TradeRouteLegPoint.GAP,
            new TradeRouteLegPoint(GATEWAY, "Gateway", "Tor"),
            TradeRouteLegPoint.gap("City desk"));
    assertThat(leg.sections())
        .containsExactly(
            new TradeRouteLegSection(
                TradeRouteLegSection.Kind.CROSSING, 0, new TradeRouteTunnel("Stanton", "Pyro")),
            new TradeRouteLegSection(TradeRouteLegSection.Kind.JUMP, 500, null));
    assertThat(leg.metres()).isEqualTo(500);
    assertThat(leg.detour())
        .isEqualTo(
            new TradeRouteDetour(
                List.of(
                    new TradeRouteDetour.Closure(
                        new TradeRouteTunnel("Pyro", "Stanton"), ClosureReason.AVOIDED_CONNECTION)),
                90.0,
                5));
  }

  @ParameterizedTest
  @EnumSource(TravelEstimate.class)
  void eachReasonOfALegMarksTheRouteAndTheLeg(TravelEstimate reason) {
    TravelLeg leg =
        new TravelLeg.Known(
            List.of(new PathPoint.UnlinkedTerminal(MINE), new PathPoint.UnlinkedTerminal(CITY)),
            List.of(new PathSection.Jump(500)),
            500.0,
            60.0,
            Set.of(reason),
            null);

    TradeRoute shown =
        describer
            .describe(List.of(new ComputedRoute(plan(60.0), List.of(leg))), request())
            .getFirst();

    assertThat(shown.estimated()).isTrue();
    assertThat(shown.legs().getFirst().estimates()).containsExactly(reason);
  }

  @ParameterizedTest
  @EnumSource(StopEstimate.class)
  void eachReasonOfAStopMarksTheRouteAndTheStop(StopEstimate reason) {
    ShipHandling loading =
        new ShipHandling(
            null,
            new LoadingJob(LoadingMode.AUTO_LOAD, new BoxMix(Map.of()), 60, null, Set.of(reason)));

    TradeRoute shown =
        describer
            .describe(
                List.of(new ComputedRoute(plan(60.0, List.of(loading)), route(60.0).legs())),
                request())
            .getFirst();

    assertThat(shown.estimated()).isTrue();
    assertThat(shown.stops().getFirst().estimates()).containsExactly(reason);
  }

  @Test
  void theDurationIsTheSumOfTheShownPartsWithACrossingAndAConvoy() {
    ShipHandling loading =
        new ShipHandling(
            null, new LoadingJob(LoadingMode.AUTO_LOAD, new BoxMix(Map.of()), 45, null, Set.of()));
    TradeRoute shown =
        describer
            .describe(
                List.of(
                    new ComputedRoute(plan(600.0, List.of(loading, loading)), route(600.0).legs())),
                request())
            .getFirst();

    double stops =
        shown.stops().stream()
            .mapToDouble(
                stop -> stop.overheadSeconds() + stop.surchargeSeconds() + stop.loadingSeconds())
            .sum();
    double legs = shown.legs().stream().mapToDouble(TradeRouteLeg::seconds).sum();
    assertThat(shown.legs().getFirst().sections())
        .extracting(TradeRouteLegSection::kind)
        .contains(TradeRouteLegSection.Kind.CROSSING);
    assertThat(stops).isEqualTo(60 + SURCHARGE + 45);
    assertThat(shown.seconds()).isEqualTo(stops + legs);
  }

  @Test
  void aRouteOfKnownValuesIsNoEstimate() {
    assertThat(describe(60.0).estimated()).isFalse();
  }

  @Test
  void aGatewayWithoutAnObjectIsNamedByItsEndOfTheConnection() {
    JumpGateway stanton = gate(1, "Stanton");
    JumpGateway pyro = gate(2, "Pyro");
    JumpConnection connection = JumpConnection.of(new JumpEdge(stanton, pyro));
    RouteNames names = new RouteNames(Map.of(), Map.of());

    assertThat(names.point(new PathPoint.UnlinkedGateway(connection, stanton.orbitId())))
        .isEqualTo(TradeRouteLegPoint.gap("Stanton Gateway"));
    assertThat(names.point(new PathPoint.UnlinkedGateway(connection, pyro.orbitId())))
        .isEqualTo(TradeRouteLegPoint.gap("Pyro Gateway"));
  }

  @Test
  void aRouteWithAnUnknownLegHasNoTime() {
    ComputedRoute route =
        new ComputedRoute(
            plan(Double.NaN),
            List.of(
                new TravelLeg.Unknown(
                    new PathPoint.UnlinkedTerminal(MINE),
                    new PathPoint.UnlinkedTerminal(CITY),
                    TravelGap.NO_TUNNEL)));

    TradeRoute shown = describer.describe(List.of(route), request()).getFirst();

    assertThat(shown.seconds()).isNull();
    assertThat(shown.profitPerHour()).isNull();
    assertThat(shown.legs().getFirst().gap()).isEqualTo(TravelGap.NO_TUNNEL);
  }

  @Test
  void aStandInOfOneShipMarksTheRouteAsAnEstimate() {
    RouteJobShip known = ship(false, Set.of());

    assertThat(estimatedWith(known, known)).isFalse();
    assertThat(estimatedWith(known, ship(false, Set.of(DriveEstimate.SUBSTITUTE_VALUES)))).isTrue();
    assertThat(estimatedWith(known, ship(true, Set.of()))).isTrue();
  }

  private boolean estimatedWith(RouteJobShip... ships) {
    ResolvedRequest request = request(Set.of(), RouteRatings.NONE, List.of(ships));
    return describer.describe(List.of(route(1.0)), request).getFirst().estimated();
  }

  private static RouteJobShip ship(boolean scuEstimated, Set<DriveEstimate> estimates) {
    RouteShipDrive drive =
        new RouteShipDrive(ORE, DriveSource.FACTORY, false, estimates, TestDrives.TS_2, null);
    return new RouteJobShip(
        ORE, null, 100, new RouteShipValues(100, List.of(), scuEstimated, drive), null);
  }

  @Test
  void aForcedTerminalTheRouteDoesNotVisitIsNamed() {
    UUID elsewhere = new UUID(0, 3);
    ResolvedRequest request = request(Set.of(MINE, elsewhere));

    assertThat(
            describer.describe(List.of(route(1.0)), request).getFirst().missingForcedTerminalIds())
        .containsExactly(elsewhere);
  }

  @Test
  void aStoredStopWithoutLoadingAdviceCanBeOpened() {
    JsonMapper json = JsonMapper.builder().build();
    ObjectNode saved = (ObjectNode) json.valueToTree(describe(3_600.0).stops().getFirst());
    saved.remove("loadingAdvice");
    TradeRouteStop stop = json.treeToValue(saved, TradeRouteStop.class);
    assertThat(stop.loadingAdvice()).isEmpty();
    assertThat(stop.terminalId()).isEqualTo(MINE);
  }

  @Test
  void whatAMemberGetsSurvivesTheStore() {
    JsonMapper json = JsonMapper.builder().build();
    TradeRouteResult result =
        TradeRouteResult.ofRoutes("v1", Instant.EPOCH, List.of(describe(3_600.0)));

    assertThat(json.readValue(json.writeValueAsBytes(result), TradeRouteResult.class))
        .isEqualTo(result);
  }

  private TradeRoute describe(double legSeconds) {
    return describer.describe(List.of(route(legSeconds)), request()).getFirst();
  }

  private static ComputedRoute route(double legSeconds) {
    TravelLeg leg =
        new TravelLeg.Known(
            List.of(
                new PathPoint.MapObject(HIDDEN),
                new PathPoint.MapObject(GATEWAY),
                new PathPoint.UnlinkedTerminal(CITY)),
            List.of(
                new PathSection.Crossing(new JumpEdge(gate(1, "Stanton"), gate(2, "Pyro"))),
                new PathSection.Jump(500)),
            500.0,
            legSeconds,
            Set.of(),
            new Detour(
                List.of(
                    new ClosedTunnel(
                        new JumpConnection(gate(2, "Pyro"), gate(1, "Stanton")),
                        ClosureReason.AVOIDED_CONNECTION)),
                90.0,
                5));
    return new ComputedRoute(plan(legSeconds), List.of(leg));
  }

  private static RoutePlan plan(double legSeconds) {
    return plan(legSeconds, List.of());
  }

  private static RoutePlan plan(double legSeconds, List<ShipHandling> atTheMine) {
    return new RoutePlan(
        List.of(
            new PlannedStop(
                MINE,
                List.of(new TradeLine(offer(MINE, TradeSide.PURCHASE, 10), 100, List.of(100))),
                atTheMine,
                60,
                SURCHARGE),
            new PlannedStop(
                CITY,
                List.of(new TradeLine(offer(CITY, TradeSide.SALE, 10_000), 100, List.of(100))),
                List.of(),
                0,
                0)),
        List.of(legSeconds),
        List.of(new RouteLot(ORE, 0, 1, List.of(100), 10, 10_000)),
        List.of(
            new ShipResult(
                1_000,
                new ShipResult.Earnings(900_000, 898_000),
                new ShipResult.Earnings(1_000_000, 999_000))),
        OptionalInt.of(5),
        REPORTED);
  }

  private static JumpGateway gate(long id, String system) {
    return new JumpGateway(new UUID(4, id), system + " Gateway", new UUID(5, id), system);
  }

  private static ResolvedRequest request() {
    return request(Set.of());
  }

  private static ResolvedRequest request(Set<UUID> forced) {
    return request(forced, RouteRatings.NONE);
  }

  private static ResolvedRequest request(Set<UUID> forced, RouteRatings ratings) {
    return request(forced, ratings, List.of());
  }

  private static ResolvedRequest request(
      Set<UUID> forced, RouteRatings ratings, List<RouteJobShip> ships) {
    RouteSnapshot snapshot =
        new RouteSnapshot(
            Set.of(),
            Map.of(MINE, terminal(MINE), CITY, terminal(CITY)),
            Set.of(),
            Map.of(),
            RouteQueries.LOADING,
            List.of(),
            ratings);
    RouteData data = mock(RouteData.class);
    when(data.geometry()).thenReturn(mock(TravelGeometry.class));
    when(data.catalogue())
        .thenReturn(
            new RouteCatalogue(
                Set.of(),
                snapshot.terminals(),
                Set.of(),
                Map.of(),
                RouteQueries.LOADING,
                List.of()));
    return new ResolvedRequest(
        ASKED,
        RouteQueries.with(RouteObjective.MAX_PROFIT),
        forced,
        data,
        snapshot,
        TravelConditions.WITHOUT_SHIP,
        ships,
        0);
  }

  private static RouteTerminal terminal(UUID id) {
    return new RouteTerminal(
        id,
        null,
        PLACE,
        LocationKind.CITY,
        Set.of(LoadingMode.LOADING_DOCK),
        32,
        false,
        null,
        null);
  }

  private static RouteOffer offer(UUID terminal, TradeSide side, long price) {
    return new RouteOffer(
            terminal, ORE, side, price, price, price + 2, 500, TradePriceAge.FRESH, true, REPORTED)
        .withSafetyMargin(10);
  }
}
