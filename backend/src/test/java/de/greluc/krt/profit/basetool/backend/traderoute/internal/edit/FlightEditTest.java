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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.edit;

import static de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide.PURCHASE;
import static de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide.SALE;
import static de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteWorld.id;
import static de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.EditDesk.routeOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCargoMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteEdit;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteEditStop;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteMark;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteTakenTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteAlternative;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteCandidate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteWorld;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.PlannedTrade;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.Test;

/**
 * The edits of a route that is being flown (REQ-TRADE-066, REQ-TRADE-140, REQ-TRADE-141,
 * REQ-TRADE-145).
 */
class FlightEditTest {

  /** Ore is bought at A, gas at B, tin at D. */
  private final RouteWorld world =
      new RouteWorld()
          .terminals("A", "B", "C", "D", "E")
          .sells("A", "ore", 100)
          .buys("B", "ore", 150)
          .sells("B", "gas", 200)
          .buys("C", "gas", 300)
          .buys("C", "ore", 160)
          .buys("D", "gas", 400)
          .buys("D", "ore", 900)
          .sells("D", "tin", 50)
          .buys("E", "tin", 500)
          .buys("A", "gas", 350);

  private final FlightOnDesk flight = new FlightOnDesk();
  private EditDesk desk;

  @Test
  void aSmallerPurchaseReplansWhatFollowsAndKeepsWhatWasBought() {
    start(false, "A", "B", "C");
    flight.tick(0, 0, "ore", PURCHASE, 90, 100);

    TradeRoute route = routeOf(replan());

    assertThat(cargo(route)).containsExactly("ore A>B 90", "gas B>C 100");
    assertThat(route.profit()).isEqualByComparingTo("14500");
    assertThat(scuAt(route, 0, "ore")).isEqualTo(90);
  }

  @Test
  void theCargoAboardIsSoldAtTheRemainingStopsAndNotPaidAgain() {
    start(false, "A", "B", "C");
    flight.tick(0, "ore", PURCHASE);
    flight.towards(1);

    TradeRoute route = routeOf(edit(RouteCargoMode.REPLAN, "A", "B", "D"));

    assertThat(cargo(route)).containsExactly("ore A>D 100");
    assertThat(route.profit()).isEqualByComparingTo("80000");
    assertThat(route.capital()).isEqualByComparingTo("10000");
    assertThat(changes(route))
        .containsExactly(
            "DROPPED ore A>B 100>0", "NOT_SELLABLE_AS_PLANNED gas B>C 100>0", "NEW ore A>D 0>100");
  }

  @Test
  void whatIsDoneStaysAndCountsInTheFigures() {
    start(false, "A", "B", "C");
    flight.tick(0, "ore", PURCHASE);
    flight.at(1);
    flight.tick(0, 1, "ore", SALE, 100, 155);

    TradeRoute route = routeOf(edit(RouteCargoMode.REPLAN, "A", "B", "D"));

    assertThat(cargo(route)).containsExactly("ore A>B 100", "gas B>D 100");
    assertThat(route.profit()).isEqualByComparingTo("25500");
    assertThat(route.lots().getFirst().salePrice()).isEqualByComparingTo("155");
  }

  @Test
  void eachShipFundsItsNextPurchaseFromItsOwnSaleBeforeTheConvoyAddsUpThePeaks() {
    world.ship(100, null).ship(40, null);
    desk = new EditDesk(world, flight);
    flight.start(desk.plan(convoy(5), "A", "B", "C"));
    flight.tick(0, 0, "ore", PURCHASE, 100, 110);
    flight.tick(1, 0, "ore", PURCHASE, 40, 95);
    flight.at(1);
    flight.tick(0, 1, "ore", SALE, 100, 250);

    TradeRoute route = routeOf(replan());

    assertThat(route.capital()).isEqualByComparingTo("17500");
    assertThat(route.ships().getFirst().capital()).isEqualByComparingTo("11000");
    assertThat(route.ships().getLast().capital()).isEqualByComparingTo("6500");
    assertThat(route.ships().getFirst().profit()).isEqualByComparingTo("24000");
    assertThat(route.ships().getLast().profit()).isEqualByComparingTo("6200");
    assertThat(route.ships().getFirst().cautious().profit()).isEqualByComparingTo("21500");
    assertThat(route.ships().getLast().cautious().profit()).isEqualByComparingTo("4900");
    assertThat(route.profit()).isEqualByComparingTo("30200");
    assertThat(route.cautious().profit()).isEqualByComparingTo("26400");
  }

  @Test
  void aDeviatingPurchaseKeepsItsLastMarketReportWhenReplanned() {
    start(false, "A", "B", "C");
    var planned = flight.state().route().stops().getFirst().trades().getFirst();
    flight.tick(0, 0, "ore", PURCHASE, 100, 110);
    flight.at(1);

    var bought = routeOf(replan()).stops().getFirst().trades().getFirst();

    assertThat(bought.price()).isEqualByComparingTo("110");
    assertThat(bought.cautiousPrice()).isEqualByComparingTo("110");
    assertThat(bought.lastPrice()).isEqualByComparingTo(planned.lastPrice());
    assertThat(bought.reportedAt()).isEqualTo(planned.reportedAt());
  }

  @Test
  void noBlockChangesWhatIsDone() {
    world.buys("E", "gas", 210);
    start(false, "A", "B", "C", "E");
    flight.tick(0, "ore", PURCHASE);
    flight.at(1);
    flight.tick(0, 1, "ore", SALE, 90, 155);
    RouteMark demand = new RouteMark(id("C"), id("gas"), SALE, 40);
    TradeRoute kept =
        routeOf(
            desk.replan(
                new RouteEdit(flight.base(), null, null, List.of(demand), null),
                RouteCargoMode.KEEP));
    TradeRouteAlternative more =
        Objects.requireNonNull(
                Objects.requireNonNull(desk.alternatives(onFlight(), 1).result()).alternatives())
            .getFirst();
    TradeRoute taken =
        routeOf(
            desk.take(
                onFlight(),
                new RouteTakenTrade(
                    more.commodityId(), more.buyStop(), more.sellStop(), more.scu())));
    TradeRoute held = routeOf(edit(RouteCargoMode.HOLD, "A", "B", "C", "E", "D"));
    TradeRoute planned = routeOf(edit(RouteCargoMode.REPLAN, "A", "B", "D"));
    TradeRoute searched = routeOf(desk.optimise(searching(false)));

    assertThat(List.of(kept, taken, held, planned, searched))
        .allSatisfy(route -> {
          assertThat(terminals(route)).startsWith("A", "B");
          assertThat(scuAt(route, 0, "ore")).isEqualTo(100);
          assertThat(scuAt(route, 1, "ore")).isEqualTo(90);
          assertThat(route.lots().getFirst().purchasePrice()).isEqualByComparingTo("100");
          assertThat(route.lots().getFirst().salePrice()).isEqualByComparingTo("155");
        });
  }

  @Test
  void aTickedTradeKeepsItsTimeInTheDuration() {
    start(false, "A", "B", "C");
    double planned = Objects.requireNonNull(flight.state().route().seconds());
    flight.tick(0, "ore", PURCHASE);
    flight.at(1);
    flight.tick(1, "ore", SALE);

    assertThat(routeOf(replan()).seconds()).isCloseTo(planned, Offset.offset(1e-6));
  }

  @Test
  void aStopMovedAwayAndBackRestoresTheLastFullPlan() {
    start(false, "A", "B", "C");
    List<String> planned = cargo(flight.state().route());

    TradeRoute moved = routeOf(edit(RouteCargoMode.KEEP, "A", "C", "B"));
    assertThat(cargo(moved)).containsExactly("ore A>B 100");
    assertThat(changes(moved))
        .containsExactly("KEPT ore A>B 100>100", "NOT_SELLABLE_AS_PLANNED gas B>C 100>0");
    TradeRoute back = routeOf(edit(RouteCargoMode.KEEP, "A", "B", "C"));

    assertThat(cargo(back)).containsExactlyElementsOf(planned);
    assertThat(changes(back)).containsExactly("KEPT ore A>B 100>100", "KEPT gas B>C 100>100");
  }

  @Test
  void theCargoAboardFindsItsSaleAgainOnceTheStopIsBack() {
    start(false, "A", "B", "C");
    flight.tick(0, "ore", PURCHASE);

    TradeRoute without = routeOf(edit(RouteCargoMode.KEEP, "A", "C"));
    assertThat(cargo(without)).containsExactly("ore A>C 100");
    TradeRoute back = routeOf(edit(RouteCargoMode.KEEP, "A", "B", "C"));

    assertThat(cargo(back)).containsExactly("ore A>B 100", "gas B>C 100");
  }

  @Test
  void whatWasBoughtAfterACutStaysWithTheSaleItWasBoughtFor() {
    start(false, "A", "B", "C");
    List<RouteMark> demand =
        List.of(
            new RouteMark(id("C"), id("ore"), SALE, 40),
            new RouteMark(id("B"), id("ore"), SALE, 60),
            new RouteMark(id("B"), id("gas"), PURCHASE, 60));
    TradeRoute shared =
        routeOf(
            desk.replan(
                new RouteEdit(flight.base(), null, null, demand, null), RouteCargoMode.REPLAN));
    assertThat(cargo(shared)).contains("ore A>B 60", "ore A>C 40");
    assertThat(cargo(routeOf(edit(RouteCargoMode.KEEP, "A", "C")))).containsExactly("ore A>C 40");
    flight.tick(0, "ore", PURCHASE);

    TradeRoute back = routeOf(edit(RouteCargoMode.KEEP, "A", "B", "C"));

    assertThat(cargo(back)).contains("ore A>C 40").doesNotContain("ore A>B 60");
  }

  @Test
  void aNewPlanIsTheOneAKeptPlanRefersTo() {
    start(false, "A", "B", "C");
    edit(RouteCargoMode.KEEP, "A", "C", "B");
    TradeRoute anew = routeOf(edit(RouteCargoMode.REPLAN, "A", "C"));
    assertThat(cargo(anew)).containsExactly("ore A>C 100");

    TradeRoute back = routeOf(edit(RouteCargoMode.KEEP, "A", "B", "C"));

    assertThat(cargo(back)).containsExactly("ore A>C 100");
  }

  @Test
  void aSkippedPurchaseIsNoCargo() {
    start(false, "A", "B", "C");
    flight.towards(1);

    TradeRoute route = routeOf(replan());

    assertThat(cargo(route)).containsExactly("gas B>C 100");
    assertThat(route.stops().getFirst().trades()).isEmpty();
    assertThat(route.stops().getFirst().loadingAdvice()).isEmpty();
    assertThat(route.stops().get(1).loadingAdvice()).isNotEmpty();
  }

  @Test
  void theShipsShareTheirStopButNotTheirTicks() {
    world.ship(100, null).ship(40, null);
    desk = new EditDesk(world, flight);
    flight.start(desk.plan(convoy(0), "A", "B"));
    flight.tick(0, 0, "ore", PURCHASE, 50, 100);

    TradeRoute route = routeOf(replan());

    assertThat(route.lots())
        .singleElement()
        .satisfies(lot -> assertThat(lot.scuPerShip()).containsExactly(50, 40));
    assertThat(route.stops().getFirst().trades())
        .singleElement()
        .satisfies(trade -> assertThat(trade.scuPerShip()).containsExactly(50, 40));
  }

  @Test
  void aPurchaseIsPaidFromTheCashAtHand() {
    world.ship(100, 10_000L);
    desk = new EditDesk(world, flight);
    flight.start(desk.plan(route(3, false).withShips(List.of(ship(10_000L))), "A", "B", "C"));
    flight.tick(0, "ore", PURCHASE);
    flight.at(1);
    flight.tick(0, 1, "ore", SALE, 100, 60);

    assertThat(cargo(routeOf(replan()))).containsExactly("ore A>B 100", "gas B>C 30");
  }

  @Test
  void doneStopsTheCurrentStopAndTheShipsCannotChange() {
    start(false, "A", "B", "C");
    flight.tick(0, "ore", PURCHASE);
    flight.at(1);

    refuses(() -> edit(RouteCargoMode.REPLAN, "B", "C"), Refusal.STOPS);
    refuses(() -> edit(RouteCargoMode.REPLAN, "A", "D", "C"), Refusal.STOPS);
    refuses(() -> edit(RouteCargoMode.REPLAN, "A"), Refusal.STOPS);
    refuses(
        () ->
            desk.replan(
                new RouteEdit(
                    flight.base(), route(3, false).withShips(List.of(ship(5L))), null, null, null),
                RouteCargoMode.REPLAN),
        Refusal.BASE);
    refuses(() -> desk.candidates(onFlight(), 1, false, null), Refusal.POSITION);
    refuses(() -> desk.alternatives(onFlight(), 0), Refusal.POSITION);
  }

  @Test
  void aDoneStopIsNoStopAgain() {
    start(false, "A", "B");
    flight.tick(0, "ore", PURCHASE);
    flight.at(1);
    flight.tick(1, "ore", SALE);

    assertThat(candidates(2))
        .extracting(candidate -> candidate.stop().terminalName())
        .contains("C", "D")
        .doesNotContain("A", "B");
  }

  @Test
  void anAppendedStopShowsTheFiguresOfTheWholeRoute() {
    start(false, "A", "B");
    flight.tick(0, "ore", PURCHASE);
    flight.at(1);

    TradeRouteCandidate best = candidates(2).getFirst();
    TradeRoute taken = routeOf(edit(RouteCargoMode.REPLAN, "A", "B", best.stop().terminalName()));

    assertThat(best.stop().terminalName()).isEqualTo("D");
    assertThat(best.figures().profit()).isEqualByComparingTo("80000");
    assertThat(taken.profit()).isEqualByComparingTo("80000");
    assertThat(best.movedSales())
        .singleElement()
        .satisfies(line -> assertThat(line.buyTerminalName()).isEqualTo("A"));
  }

  @Test
  void aMarkAtTheCurrentStopSendsTheCargoOn() {
    start(false, "A", "B", "C");
    flight.tick(0, "ore", PURCHASE);
    flight.at(1);
    RouteMark noDemand = new RouteMark(id("B"), id("ore"), SALE, 0);

    TradeRoute route =
        routeOf(
            desk.replan(
                new RouteEdit(flight.base(), null, null, List.of(noDemand), null),
                RouteCargoMode.REPLAN));

    assertThat(cargo(route)).containsExactly("ore A>C 100");
    assertThat(route.marks()).containsExactly(noDemand);
  }

  @Test
  void anAlternativeIsNamedAndTakenByItsStopsOnTheWholeRoute() {
    world.buys("E", "gas", 210);
    start(false, "A", "B", "C", "E");
    flight.tick(0, "ore", PURCHASE);
    flight.at(1);
    RouteMark some = new RouteMark(id("C"), id("gas"), SALE, 40);
    desk.replan(
        new RouteEdit(flight.base(), null, null, List.of(some), null), RouteCargoMode.REPLAN);
    flight.tick(1, "ore", SALE);
    desk.replan(onFlight(), RouteCargoMode.KEEP);

    assertThat(
            Objects.requireNonNull(
                Objects.requireNonNull(desk.alternatives(onFlight(), 1).result()).alternatives()))
        .allSatisfy(more -> assertThat(more.buyStop()).isEqualTo(1));
    refuses(() -> desk.take(onFlight(), new RouteTakenTrade(id("ore"), 0, 2, 1)), Refusal.PATH);
  }

  @Test
  void aRoundTripReturnsToItsFirstStop() {
    start(true, "A", "B");
    assertThat(cargo(flight.state().route())).containsExactly("ore A>B 100", "gas B>A 100");
    flight.tick(0, "ore", PURCHASE);

    assertThat(cargo(routeOf(replan()))).containsExactly("ore A>B 100", "gas B>A 100");

    flight.at(1);
    flight.tick(1, "ore", SALE);
    TradeRoute route = routeOf(edit(RouteCargoMode.REPLAN, "A", "B", "D"));

    assertThat(route.roundTrip()).isTrue();
    assertThat(route.stops())
        .extracting(TradeRouteStop::terminalName)
        .containsExactly("A", "B", "D", "A");
    assertThat(cargo(route)).containsExactly("ore A>B 100", "gas B>D 100");
    assertThat(route.stops().getLast().overheadSeconds()).isZero();
  }

  @Test
  void onTheWayBackARoundTripHasNoRoomForAnotherStop() {
    start(true, "A", "B");
    flight.tick(0, "ore", PURCHASE);
    flight.at(1);
    flight.tick(1, "ore", SALE);
    flight.tick(1, "gas", PURCHASE);
    flight.towards(2);

    refuses(() -> edit(RouteCargoMode.REPLAN, "A", "B", "D"), Refusal.STOPS);
    refuses(
        () ->
            desk.replan(
                new RouteEdit(flight.base(), route(3, false), null, null, null),
                RouteCargoMode.REPLAN),
        Refusal.STOPS);
    assertThat(cargo(routeOf(replan()))).containsExactly("ore A>B 100", "gas B>A 100");
  }

  @Test
  void aSearchKeepsWhatIsDoneAndTheNextStop() {
    for (boolean roundTrip : List.of(false, true)) {
      start(roundTrip, "A", "B");
      flight.tick(0, "ore", PURCHASE);

      assertThat(terminals(routeOf(desk.optimise(searching(roundTrip)))))
          .startsWith("A")
          .contains("D");

      start(roundTrip, "A", "B");
      flight.tick(0, "ore", PURCHASE);
      flight.towards(1);

      assertThat(terminals(routeOf(desk.optimise(searching(roundTrip)))))
          .startsWith("A", "B")
          .contains("D");
    }
  }

  @Test
  void theResultIsTheFlightsOwnAndNamesTheWholeRequest() {
    start(false, "A", "B", "C");
    flight.tick(0, "ore", PURCHASE);
    RouteJob first = replan();
    String fingerprint = desk.lastFingerprint();
    replan();

    assertThat(first.request()).isEqualTo(flight.state().request());
    assertThat(first.ships()).isEqualTo(flight.state().ships());
    assertThat(desk.lastFingerprint()).isNotEqualTo(fingerprint);
  }

  private void start(boolean roundTrip, String... stops) {
    if (desk == null) {
      world.ship(100, null);
      desk = new EditDesk(world, flight);
    }
    flight.start(desk.plan(route(3, roundTrip), stops));
  }

  private RouteEdit searching(boolean roundTrip) {
    return new RouteEdit(flight.base(), route(3, roundTrip), unpinned("A", "B"), null, null);
  }

  private RouteEdit onFlight() {
    return new RouteEdit(flight.base(), null, null, null, null);
  }

  private RouteJob replan() {
    return desk.replan(onFlight(), RouteCargoMode.REPLAN);
  }

  private RouteJob edit(RouteCargoMode mode, String... stops) {
    return desk.replan(new RouteEdit(flight.base(), null, EditDesk.stops(stops), null, null), mode);
  }

  private List<TradeRouteCandidate> candidates(int position) {
    return Objects.requireNonNull(
            Objects.requireNonNull(desk.candidates(onFlight(), position, false, null).result())
                .candidates())
        .upToHere();
  }

  private static List<RouteEditStop> unpinned(String... names) {
    return Stream.of(names).map(name -> new RouteEditStop(id(name), false)).toList();
  }

  private static RouteRequest route(int maxStops, boolean roundTrip) {
    return RouteWorld.request(maxStops, roundTrip).withShips(List.of(ship(null)));
  }

  private static RouteRequest convoy(int margin) {
    return RouteWorld.request(3, false, margin).withShips(List.of(ship(null), ship(null)));
  }

  private static RouteShipEntry ship(Long capital) {
    return new RouteShipEntry(new UUID(3, 3), null, null, null, 0, capital, null, null);
  }

  private static int scuAt(TradeRoute route, int stop, String commodity) {
    return route.stops().get(stop).trades().stream()
        .filter(trade -> trade.commodityId().equals(id(commodity)))
        .findFirst()
        .orElseThrow()
        .scu();
  }

  private static List<String> terminals(TradeRoute route) {
    return route.stops().stream().map(TradeRouteStop::terminalName).toList();
  }

  private static void refuses(ThrowingCallable edit, Refusal refusal) {
    assertThatThrownBy(edit)
        .isInstanceOfSatisfying(
            TradeRouteProblemException.class,
            problem -> assertThat(problem.getProblemCode()).isEqualTo(refusal.code));
  }

  private static List<String> cargo(TradeRoute route) {
    return PlannedTrade.of(route).stream()
        .map(trade ->
            "%s %s>%s %d"
                .formatted(
                    nameOf(trade.commodityId()),
                    nameOf(trade.buyTerminalId()),
                    nameOf(trade.sellTerminalId()),
                    trade.scu()))
        .toList();
  }

  private static List<String> changes(TradeRoute route) {
    return Objects.requireNonNull(route.change()).lines().stream()
        .map(line ->
            "%s %s %s>%s %d>%d"
                .formatted(
                    line.status(),
                    line.commodityName(),
                    line.buyTerminalName(),
                    line.sellTerminalName(),
                    line.scuBefore(),
                    line.scuAfter()))
        .toList();
  }

  private static String nameOf(UUID id) {
    return Stream.of("A", "B", "C", "D", "E", "ore", "gas", "tin")
        .filter(name -> id(name).equals(id))
        .findFirst()
        .orElseThrow();
  }

  private enum Refusal {
    STOPS(TradeRouteProblemCode.TRADE_ROUTE_STOPS_INVALID),
    BASE(TradeRouteProblemCode.TRADE_ROUTE_BASE_NOT_USABLE),
    POSITION(TradeRouteProblemCode.TRADE_ROUTE_POSITION_INVALID),
    PATH(TradeRouteProblemCode.TRADE_ROUTE_PATH_NOT_FITTING);

    private final TradeRouteProblemCode code;

    Refusal(TradeRouteProblemCode code) {
      this.code = code;
    }
  }
}
