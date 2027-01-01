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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.deviation;

import static de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteWorld.id;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeOfferFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePrice;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceAge;
import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCommodityFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobLoadout;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteMark;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteDetour;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteDeviations;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteDifference;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteLeg;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteLot;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteShipDeviation;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStopDeviation;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteTradeDeviation;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteTunnel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteWorld;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.ClosureReason;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** What a stored route shows beside today's data (REQ-TRADE-006, REQ-TRADE-085). */
class RouteDeviationsTest {

  private static final UUID HANGAR_SHIP = UUID.randomUUID();
  private static final UUID DRIVE = UUID.randomUUID();
  private static final int PLANNED = 100;
  private static final RouteRequest ASKED = RouteWorld.request(5, false);

  /** Ore is bought at A for 100 and sold at B for 200. */
  private final TradeRoute stored = route(10_000, 1_800.0, null);

  private final RouteDeviations deviations =
      new RouteDeviations(BoundProperties.defaults(TradeRouteProperties.class));

  @Test
  void anUnchangedRouteHasNoDeviation() {
    TradeRouteDeviations found =
        found(world().reports(purchase("100", 500L, 4, 0)).reports(sale("200", 500L, 3, 0)));

    assertThat(found.computable()).isTrue();
    assertThat(found.stops()).isEmpty();
    assertThat(found.ships()).isEmpty();
    assertThat(found.changedDetours()).isEmpty();
  }

  @Test
  void theFiguresStandOldBesideNewInFullAndInPercent() {
    TradeRouteDeviations found =
        deviations.between(
            baseline(stored),
            route(12_500, 900.0, null),
            market(world()),
            shipsToday(ship(PLANNED, DRIVE, false)));

    assertThat(found.profit()).isEqualTo(difference("10000", "12500", "2500", "25.0"));
    assertThat(found.seconds()).isEqualTo(difference("1800.0", "900.0", "-900.0", "-50.0"));
    assertThat(found.profitPerHour()).isEqualTo(difference("20000", "50000", "30000", "150.0"));
  }

  @Test
  void aFigureThatIsUnknownOnOneSideHasNoDifference() {
    TradeRouteDeviations found =
        deviations.between(
            baseline(stored),
            route(12_500, null, null),
            market(world()),
            shipsToday(ship(PLANNED, DRIVE, false)));

    assertThat(found.seconds())
        .isEqualTo(new TradeRouteDifference(new BigDecimal("1800.0"), null, null, null));
  }

  @Test
  void aStoredZeroHasNoPercent() {
    assertThat(TradeRouteDifference.of(BigDecimal.ZERO, BigDecimal.TEN).percent()).isNull();
  }

  @ParameterizedTest
  @CsvSource({
    "100,500,1,0,SOLD_OUT,0",
    "100,0,4,0,SOLD_OUT,0",
    ",500,4,0,SOLD_OUT,0",
    "100,99,4,0,AMOUNT_SHORT,99",
    "100,500,4,8,PRICE_STALE,500",
    "100,500,4,16,PRICE_EXPIRED,500"
  })
  void eachCaseOfAPurchaseIsMarkedAtItsStop(
      @Nullable String price,
      long stock,
      int grade,
      int days,
      TradeRouteTradeDeviation.Kind kind,
      int remaining) {
    TradeRouteDeviations found =
        found(
            world().reports(purchase(price, stock, grade, days)).reports(sale("200", 500L, 3, 0)));

    assertThat(found.stops()).singleElement().returns(0, TradeRouteStopDeviation::stop);
    assertThat(onlyTrade(found, 0).kinds()).containsExactly(kind);
    assertThat(onlyTrade(found, 0).plannedScu()).isEqualTo(PLANNED);
    assertThat(onlyTrade(found, 0).remainingScu()).isEqualTo(remaining);
  }

  @ParameterizedTest
  @CsvSource({
    "200,500,7,0,NO_DEMAND",
    ",500,3,0,NO_DEMAND",
    "200,99,3,0,AMOUNT_SHORT",
    "200,500,3,8,PRICE_STALE",
    "200,500,3,16,PRICE_EXPIRED"
  })
  void eachCaseOfASaleIsMarkedAtItsStop(
      @Nullable String price,
      long demand,
      int grade,
      int days,
      TradeRouteTradeDeviation.Kind kind) {
    TradeRouteDeviations found =
        found(
            world().reports(purchase("100", 500L, 4, 0)).reports(sale(price, demand, grade, days)));

    assertThat(onlyTrade(found, 1).kinds()).containsExactly(kind);
  }

  @Test
  void exactlyThePlannedAmountIsEnough() {
    TradeRouteDeviations found =
        found(
            world()
                .reports(purchase("100", (long) PLANNED, 4, 0))
                .reports(sale("200", (long) PLANNED, 3, 0)));

    assertThat(found.stops()).isEmpty();
  }

  @Test
  void aMissingPriceRowIsSoldOutAndWithoutDemand() {
    TradeRouteDeviations found = found(world());

    assertThat(onlyTrade(found, 0).kinds())
        .containsExactlyInAnyOrder(
            TradeRouteTradeDeviation.Kind.SOLD_OUT, TradeRouteTradeDeviation.Kind.NOT_SELLABLE);
    assertThat(onlyTrade(found, 1).kinds())
        .containsExactly(TradeRouteTradeDeviation.Kind.NO_DEMAND);
  }

  @ParameterizedTest
  @CsvSource({"500,7,0", "500,3,16"})
  void aPurchaseWhoseSaleIsGoneCannotBeSoldAsPlanned(long demand, int grade, int days) {
    TradeRouteDeviations found =
        found(
            world().reports(purchase("100", 500L, 4, 0)).reports(sale("200", demand, grade, days)));

    assertThat(onlyTrade(found, 0).kinds())
        .containsExactly(TradeRouteTradeDeviation.Kind.NOT_SELLABLE);
  }

  @Test
  void anUnknownDemandIsNoDeviation() {
    TradeRouteDeviations found =
        found(world().reports(purchase("100", 500L, 4, 0)).reports(sale("200", null, 3, 0)));

    assertThat(found.stops()).isEmpty();
  }

  @Test
  void theAmountOfOnePlannedRunHasToCoverThePlan() {
    RouteWorld today =
        world().reports(purchase("100", 200L, 4, 0)).reports(sale("200", 500L, 3, 0));

    assertThat(found(today, ASKED.withPlannedRuns(2)).stops()).isEmpty();
    assertThat(onlyTrade(found(today, ASKED.withPlannedRuns(3)), 0))
        .returns(66, TradeRouteTradeDeviation::remainingScu)
        .returns(
            Set.of(TradeRouteTradeDeviation.Kind.AMOUNT_SHORT), TradeRouteTradeDeviation::kinds);
  }

  @Test
  void aTradeTheMembersOwnFiltersKeepOutIsNamed() {
    RouteWorld today =
        world().reports(purchase("100", 500L, 4, 0)).reports(sale("200", 500L, 3, 0));
    RouteCommodityFilters withoutOre =
        RouteCommodityFilters.DEFAULT.withExcludedIds(Set.of(id("ore")));

    TradeRouteDeviations found = found(today, ASKED.withCommodities(withoutOre));

    assertThat(onlyTrade(found, 0).kinds())
        .containsExactlyInAnyOrder(
            TradeRouteTradeDeviation.Kind.FILTERED_OUT, TradeRouteTradeDeviation.Kind.NOT_SELLABLE);
    assertThat(onlyTrade(found, 1).kinds())
        .containsExactly(TradeRouteTradeDeviation.Kind.FILTERED_OUT);
  }

  @Test
  void theMembersMarkCountsLikeTheData() {
    RouteWorld today =
        world().reports(purchase("100", 500L, 4, 0)).reports(sale("200", 500L, 3, 0));

    assertThat(onlyTrade(found(today, mark(0)), 0).kinds())
        .containsExactly(TradeRouteTradeDeviation.Kind.SOLD_OUT);
    assertThat(onlyTrade(found(today, mark(40)), 0))
        .returns(40, TradeRouteTradeDeviation::remainingScu)
        .returns(
            Set.of(TradeRouteTradeDeviation.Kind.AMOUNT_SHORT), TradeRouteTradeDeviation::kinds);
  }

  @ParameterizedTest
  @CsvSource({
    "109,9.0,false",
    "109.99,10.0,false",
    "110,10.0,true",
    "91,-9.0,false",
    "90,-10.0,true"
  })
  void aPriceChangeIsHighlightedFromTenPercentOn(
      String price, String percent, boolean highlighted) {
    TradeRouteDeviations found =
        found(world().reports(purchase(price, 500L, 4, 0)).reports(sale("200", 500L, 3, 0)));

    TradeRouteTradeDeviation trade = onlyTrade(found, 0);
    assertThat(trade.kinds()).isEmpty();
    assertThat(trade.price().before()).isEqualByComparingTo("100");
    assertThat(trade.price().now()).isEqualByComparingTo(price);
    assertThat(trade.price().percent()).isEqualTo(new BigDecimal(percent));
    assertThat(trade.priceHighlighted()).isEqualTo(highlighted);
  }

  @ParameterizedTest
  @CsvSource({"109,181,", "110,190,10.0", "110,160,-20.0", "130,160,30.0"})
  void theListNamesTheLargestPriceChangeFromTenPercentOn(
      String bought, String sold, @Nullable BigDecimal largest) {
    MarketToday today =
        MarketToday.ofEveryOffer(
            world().reports(purchase(bought, 500L, 4, 0)).reports(sale(sold, 500L, 3, 0)).data(),
            RouteWorld.NOW);

    assertThat(deviations.largestPriceChange(stored, today)).isEqualTo(largest);
  }

  @ParameterizedTest
  @CsvSource({"105,121,5.0,10.0,true,10.0", "120,111,20.0,0.9,true,20.0", "109,119,9.0,8.2,false,"})
  void thePriceThatMovedMoreDecidesAndEachIsComparedWithItsOwn(
      String expectedNow,
      String lastNow,
      BigDecimal expectedPercent,
      BigDecimal lastPercent,
      boolean highlighted,
      @Nullable BigDecimal largest) {
    TradeRoute planned =
        stored.withStops(
            List.of(
                stop("A", "Stanton", TradeSide.PURCHASE, 100, new BigDecimal("110")),
                stored.stops().getLast()));
    RouteWorld today =
        world().reports(averaged(lastNow, expectedNow)).reports(sale("200", 500L, 3, 0));

    TradeRouteDeviations found =
        deviations.between(
            baseline(planned), planned, market(today), shipsToday(ship(PLANNED, DRIVE, false)));

    assertThat(onlyTrade(found, 0))
        .returns(expectedPercent, trade -> trade.price().percent())
        .returns(lastPercent, trade -> trade.lastPrice().percent())
        .returns(highlighted, TradeRouteTradeDeviation::priceHighlighted);
    assertThat(
            deviations.largestPriceChange(
                planned, MarketToday.ofEveryOffer(today.data(), RouteWorld.NOW)))
        .isEqualTo(largest);
  }

  @Test
  void aRouteStoredWithoutTheLastPriceComparesItWithTheOneItWasPlannedWith() {
    TradeRouteDeviations found =
        found(world().reports(averaged("110", "100")).reports(sale("200", 500L, 3, 0)));

    assertThat(onlyTrade(found, 0).price().difference()).isZero();
    assertThat(onlyTrade(found, 0).lastPrice())
        .isEqualTo(difference("100", "110.00", "10.00", "10.0"));
  }

  private static TradeOfferFacts averaged(String last, String average) {
    return new TradeOfferFacts(
        id("A"),
        id("ore"),
        TradePrice.of(new BigDecimal(last), new BigDecimal(average)),
        500L,
        4,
        null,
        null,
        null,
        null,
        daysAgo(0));
  }

  @Test
  void aTerminalThatIsGoneMarksItsStopAlone() {
    RouteWorld today = new RouteWorld().terminals("A").reports(purchase("100", 500L, 4, 0));

    TradeRouteDeviations found =
        deviations.notComputable(
            baseline(stored), market(today), shipsToday(ship(PLANNED, DRIVE, false)), Set.of());

    assertThat(found.computable()).isFalse();
    assertThat(found.profit())
        .isEqualTo(new TradeRouteDifference(new BigDecimal("10000"), null, null, null));
    assertThat(found.stops().get(1))
        .isEqualTo(
            new TradeRouteStopDeviation(
                1, TradeRouteStopDeviation.Obstacle.TERMINAL_GONE, List.of()));
    assertThat(onlyTrade(found, 0).kinds())
        .containsExactly(TradeRouteTradeDeviation.Kind.NOT_SELLABLE);
  }

  @Test
  void aStopInASystemOutOfReachIsMarked() {
    RouteWorld today =
        world().reports(purchase("100", 500L, 4, 0)).reports(sale("200", 500L, 3, 0));

    TradeRouteDeviations found =
        deviations.notComputable(
            baseline(stored),
            market(today),
            shipsToday(ship(PLANNED, DRIVE, false)),
            Set.of("Pyro"));

    assertThat(found.stops())
        .containsExactly(
            new TradeRouteStopDeviation(
                1, TradeRouteStopDeviation.Obstacle.UNREACHABLE, List.of()));
  }

  @Test
  void aShipIsMarkedWithEverythingThatIsDifferent() {
    UUID newDrive = UUID.randomUUID();

    assertThat(ofShips(shipsToday(ship(60, newDrive, true))))
        .containsExactly(
            new TradeRouteShipDeviation(
                0,
                Set.of(
                    TradeRouteShipDeviation.Kind.LOADOUT_CHANGED,
                    TradeRouteShipDeviation.Kind.CHOSEN_LOADOUT_GONE),
                PLANNED,
                60,
                DRIVE,
                newDrive));
    assertThat(ofShips(shipsToday(ship(PLANNED, newDrive, false))).getFirst().kinds())
        .containsExactly(TradeRouteShipDeviation.Kind.LOADOUT_CHANGED);
  }

  @Test
  void aLoadoutThatCarriesOrFliesOtherwiseIsNamed() {
    RouteShipDrive own = drive(false, TestDrives.TS_2, "4.10.0");

    assertThat(
            List.of(
                hold(List.of(1), own),
                hold(List.of(1, 8), drive(true, TestDrives.TS_2, "4.10.0")),
                hold(List.of(1, 8), drive(true, TestDrives.TS_2, "4.11.0")),
                hold(List.of(1, 8), drive(false, TestDrives.BEACON, "4.10.0"))))
        .allSatisfy(now ->
            assertThat(kindsOf(hold(List.of(1, 8), own), now))
                .containsExactly(TradeRouteShipDeviation.Kind.LOADOUT_CHANGED));
  }

  @Test
  void newGameDataAloneIsNoOtherLoadout() {
    RouteShipDrive own = drive(false, TestDrives.TS_2, "4.10.0");
    RouteShipDrive unversioned = drive(false, TestDrives.TS_2, null);

    assertThat(kindsOf(own, drive(false, TestDrives.BEACON, "4.11.0"))).isEmpty();
    assertThat(kindsOf(own, drive(false, TestDrives.TS_2, "4.11.0"))).isEmpty();
    assertThat(kindsOf(unversioned, drive(false, TestDrives.BEACON, null))).isEmpty();
  }

  @Test
  void aHangarShipThatIsGoneCountsAsItsType() {
    RouteJobShip asType = new RouteJobShip(new UUID(1, 1), null, 120, values(120, DRIVE), null);

    assertThat(ofShips(new ShipsToday(List.of(asType), Set.of(0), Set.of(), Set.of())))
        .containsExactly(
            new TradeRouteShipDeviation(
                0,
                Set.of(TradeRouteShipDeviation.Kind.HANGAR_SHIP_GONE),
                PLANNED,
                120,
                DRIVE,
                DRIVE));
  }

  @Test
  void aShipWithoutCargoSpaceMakesTheRouteNotComputable() {
    TradeRouteDeviations found =
        deviations.notComputable(
            baseline(stored),
            market(world()),
            new ShipsToday(List.of(), Set.of(), Set.of(0), Set.of(0)),
            Set.of());

    assertThat(found.computable()).isFalse();
    assertThat(found.ships())
        .containsExactly(
            new TradeRouteShipDeviation(
                0,
                Set.of(TradeRouteShipDeviation.Kind.NO_CARGO_SPACE),
                PLANNED,
                null,
                DRIVE,
                null));
  }

  @Test
  void aLegWithAnotherDetourIsNamed() {
    TradeRouteDetour detour =
        new TradeRouteDetour(
            List.of(
                new TradeRouteDetour.Closure(
                    new TradeRouteTunnel("Nyx", "Stanton"), ClosureReason.values()[0])),
            60.0,
            1e9);
    TradeRouteDetour longer = new TradeRouteDetour(detour.closed(), 90.0, 2e9);
    TradeRoute detoured = route(10_000, 1_800.0, detour);

    assertThat(detours(stored, detoured)).containsExactly(0);
    assertThat(detours(detoured, stored)).containsExactly(0);
    assertThat(detours(detoured, route(10_000, 1_800.0, longer))).isEmpty();
  }

  private List<Integer> detours(TradeRoute before, TradeRoute now) {
    return deviations
        .between(baseline(before), now, market(world()), shipsToday(ship(PLANNED, DRIVE, false)))
        .changedDetours();
  }

  private List<TradeRouteShipDeviation.Kind> kindsOf(RouteShipDrive before, RouteShipDrive now) {
    return kindsOf(hold(List.of(1, 8), before), hold(List.of(1, 8), now));
  }

  private List<TradeRouteShipDeviation.Kind> kindsOf(RouteShipValues before, RouteShipValues now) {
    return deviations
        .between(
            new RouteBaseline(stored, List.of(ship(before))),
            stored,
            market(world()),
            shipsToday(ship(now)))
        .ships()
        .stream()
        .flatMap(ship -> ship.kinds().stream())
        .toList();
  }

  private List<TradeRouteShipDeviation> ofShips(ShipsToday ships) {
    return deviations.between(baseline(stored), stored, market(world()), ships).ships();
  }

  private TradeRouteDeviations found(RouteWorld today, RouteMark... marks) {
    return deviations.between(
        baseline(stored),
        stored,
        market(today, ASKED, marks),
        shipsToday(ship(PLANNED, DRIVE, false)));
  }

  private static TradeRouteTradeDeviation onlyTrade(TradeRouteDeviations found, int stop) {
    return found.stops().stream()
        .filter(deviation -> deviation.stop() == stop)
        .findFirst()
        .orElseThrow()
        .trades()
        .getFirst();
  }

  private static RouteWorld world() {
    return new RouteWorld().terminals("A", "B");
  }

  private static MarketToday market(RouteWorld today) {
    return market(today, ASKED);
  }

  private static MarketToday market(RouteWorld today, RouteRequest asked, RouteMark... marks) {
    return new MarketToday(today.data(), RouteWorld.NOW, List.of(marks), asked);
  }

  private TradeRouteDeviations found(RouteWorld today, RouteRequest asked) {
    return deviations.between(
        baseline(stored), stored, market(today, asked), shipsToday(ship(PLANNED, DRIVE, false)));
  }

  private static RouteMark mark(int remaining) {
    return new RouteMark(id("A"), id("ore"), TradeSide.PURCHASE, remaining);
  }

  private static TradeOfferFacts purchase(
      @Nullable String price, @Nullable Long stock, int grade, int days) {
    return new TradeOfferFacts(
        id("A"),
        id("ore"),
        TradePrice.of(decimal(price), null),
        stock,
        grade,
        null,
        null,
        null,
        null,
        daysAgo(days));
  }

  private static TradeOfferFacts sale(
      @Nullable String price, @Nullable Long demand, int grade, int days) {
    return new TradeOfferFacts(
        id("B"),
        id("ore"),
        null,
        null,
        null,
        TradePrice.of(decimal(price), null),
        demand,
        null,
        grade,
        daysAgo(days));
  }

  @Nullable
  private static BigDecimal decimal(@Nullable String value) {
    return value == null ? null : new BigDecimal(value);
  }

  private static Instant daysAgo(int days) {
    return RouteWorld.NOW.minus(Duration.ofDays(days));
  }

  private static TradeRouteDifference difference(
      String before, String now, String difference, String percent) {
    return new TradeRouteDifference(
        new BigDecimal(before),
        new BigDecimal(now),
        new BigDecimal(difference),
        new BigDecimal(percent));
  }

  private static RouteBaseline baseline(TradeRoute route) {
    return new RouteBaseline(route, List.of(ship(PLANNED, DRIVE, false)));
  }

  private static ShipsToday shipsToday(RouteJobShip ship) {
    return new ShipsToday(List.of(ship), Set.of(), Set.of(), Set.of());
  }

  private static RouteJobShip ship(int scu, UUID drive, boolean chosenGone) {
    return new RouteJobShip(
        new UUID(1, 1),
        HANGAR_SHIP,
        scu,
        values(scu, drive),
        new RouteJobLoadout(null, chosenGone, List.of()));
  }

  private static RouteJobShip ship(RouteShipValues values) {
    return new RouteJobShip(
        new UUID(1, 1), HANGAR_SHIP, PLANNED, values, new RouteJobLoadout(null, false, List.of()));
  }

  private static RouteShipValues hold(List<Integer> sizes, RouteShipDrive drive) {
    return new RouteShipValues(PLANNED, sizes, false, drive);
  }

  private static RouteShipDrive drive(
      boolean crafted, QuantumDrive values, @Nullable String gameVersion) {
    return new RouteShipDrive(DRIVE, DriveSource.LOADOUT, crafted, Set.of(), values, gameVersion);
  }

  private static RouteShipValues values(int scu, UUID drive) {
    return new RouteShipValues(
        scu,
        List.of(),
        false,
        new RouteShipDrive(drive, DriveSource.LOADOUT, false, Set.of(), TestDrives.TS_2, null));
  }

  private static TradeRoute route(
      long profit, @Nullable Double seconds, @Nullable TradeRouteDetour detour) {
    return new TradeRoute(
        "A - B",
        BigDecimal.valueOf(profit),
        seconds,
        seconds == null ? null : BigDecimal.valueOf(Math.round(profit * 3_600 / seconds)),
        BigDecimal.valueOf(10_000),
        BigDecimal.valueOf(20_000),
        null,
        null,
        null,
        false,
        false,
        List.of(
            stop("A", "Stanton", TradeSide.PURCHASE, 100), stop("B", "Pyro", TradeSide.SALE, 200)),
        List.of(new TradeRouteLeg(600.0, 1e9, null, Set.of(), List.of(), List.of(), detour)),
        List.of(
            new TradeRouteLot(
                id("ore"),
                0,
                1,
                List.of(PLANNED),
                BigDecimal.valueOf(100),
                BigDecimal.valueOf(200))),
        List.of(),
        List.of(),
        Set.of(),
        Set.of(),
        null);
  }

  private static TradeRouteStop stop(String name, String system, TradeSide side, long price) {
    return stop(name, system, side, price, null);
  }

  private static TradeRouteStop stop(
      String name, String system, TradeSide side, long price, @Nullable BigDecimal last) {
    return new TradeRouteStop(
        id(name),
        name,
        null,
        null,
        null,
        null,
        system,
        LocationKind.CITY,
        null,
        null,
        Set.of(),
        false,
        false,
        List.of(
            new TradeRouteTrade(
                id("ore"),
                "ore",
                side,
                PLANNED,
                List.of(PLANNED),
                BigDecimal.valueOf(price),
                null,
                last,
                500,
                TradePriceAge.FRESH,
                RouteWorld.NOW,
                true,
                null,
                null)),
        0,
        0,
        0,
        Set.of(),
        Set.of(),
        null,
        List.of());
  }
}
