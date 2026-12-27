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

import static de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteWorld.id;
import static de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.EditDesk.routeOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCargoMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteEdit;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteMark;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopViolation;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteFigures;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteWorld;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.PlannedTrade;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The cargo of given stops as an edit step, with its diff (REQ-TRADE-044, REQ-TRADE-050 to
 * REQ-TRADE-065).
 */
class RouteReplanTest {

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
          .buys("E", "tin", 500);

  private final RouteRequest three = RouteWorld.request(3, false);
  private EditDesk desk;

  @BeforeEach
  void setUp() {
    world.ship(100, null);
    desk = new EditDesk(world);
  }

  @Test
  void withoutABaseARouteHasNeitherADiffNorAKeptPlan() {
    TradeRoute route = routeOf(desk.plan(three, "A", "B", "C"));

    assertThat(cargo(route)).containsExactly("ore A>B 100", "gas B>C 100");
    assertThat(route.change()).isNull();
    assertThat(route.stops()).noneMatch(stop -> stop.pinned() || stop.inserted());
  }

  @Test
  void anExpiredBaseIsRefusedAndTheSameStopsPlanWithoutIt() {
    RouteJob base = desk.plan(three, "A", "B", "C");
    TradeRoute shown = routeOf(base);
    desk.expireAll();

    refuses(() -> desk.replan(base, "A", "B"), TradeRouteProblemCode.TRADE_ROUTE_JOB_EXPIRED);
    assertThat(routeOf(desk.plan(base.request(), "A", "B", "C"))).isEqualTo(shown);
  }

  @Test
  void removingAStopReplansTheRestAndNamesWhatIsGone() {
    RouteJob base = desk.plan(three, "A", "B", "C");

    TradeRoute route = routeOf(desk.replan(base, "A", "C"));

    assertThat(cargo(route)).containsExactly("ore A>C 100");
    assertThat(changes(route))
        .containsExactly(
            "NOT_SELLABLE_AS_PLANNED ore A>B 100>0",
            "NOT_SELLABLE_AS_PLANNED gas B>C 100>0",
            "NEW ore A>C 0>100");
    assertThat(route.change().keptPlan()).isFalse();
    assertThat(route.change().before()).isEqualTo(TradeRouteFigures.of(routeOf(base)));
  }

  @Test
  void anUnchangedPlanSaysSo() {
    RouteJob base = desk.plan(three, "A", "B", "C");

    assertThat(changes(routeOf(desk.replan(base))))
        .containsExactly("UNCHANGED ore A>B 100>100", "UNCHANGED gas B>C 100>100");
  }

  @Test
  void whatSellsBetterElsewhereIsDropped() {
    RouteJob base = desk.plan(three, "A", "B", "C");

    assertThat(changes(routeOf(desk.replan(base, "A", "B", "C", "D"))))
        .containsExactly("DROPPED ore A>B 100>0", "DROPPED gas B>C 100>0", "NEW ore A>D 0>100");
  }

  @Test
  void anInsertedStopIsPinnedAndTakesItsTerminalOffTheExclusions() {
    RouteRequest without = three.withExcludedTerminalIds(Set.of(id("C"), id("E")));
    RouteJob base = desk.plan(without, "A", "B");

    RouteJob edited = desk.replan(base, "A", "B", "C");

    assertThat(edited.request().excludedTerminalIds()).containsExactly(id("E"));
    assertThat(routeOf(edited).stops())
        .extracting(TradeRouteStop::pinned, TradeRouteStop::inserted)
        .containsExactly(tuple(false, false), tuple(false, false), tuple(true, true));
    assertThat(routeOf(desk.replan(edited, "A", "C")).stops().getLast())
        .matches(stop -> stop.pinned() && stop.inserted());
  }

  @Test
  void aRemovedTerminalIsNoLongerAskedFor() {
    RouteRequest asked =
        three
            .withStartTerminalId(id("A"))
            .withEndTerminalId(id("C"))
            .withForcedTerminalIds(Set.of(id("B"), id("E")));
    RouteJob base = desk.plan(asked, "A", "B", "C");
    assertThat(routeOf(base).missingForcedTerminalIds()).containsExactly(id("E"));

    RouteRequest left = desk.replan(base, "D", "E").request();

    assertThat(left.startTerminalId()).isNull();
    assertThat(left.endTerminalId()).isNull();
    assertThat(left.forcedTerminalIds()).containsExactly(id("E"));
  }

  @Test
  void aStopThatBreaksTheChangedRequestStaysAndSaysWhat() {
    RouteJob base = desk.plan(three, "A", "B", "C");
    RouteRequest changed =
        RouteWorld.request(2, false)
            .withStartTerminalId(id("B"))
            .withEndTerminalId(id("B"))
            .withExcludedTerminalIds(Set.of(id("B")));

    TradeRoute route =
        routeOf(
            desk.replan(
                new RouteEdit(new RouteBase(base.id(), 0), changed, null, null, null),
                RouteCargoMode.REPLAN));

    assertThat(route.stops())
        .extracting(TradeRouteStop::terminalId)
        .containsExactly(id("A"), id("B"), id("C"));
    assertThat(route.stops())
        .extracting(TradeRouteStop::violations)
        .containsExactly(
            Set.of(StopViolation.START),
            Set.of(StopViolation.EXCLUDED),
            Set.of(StopViolation.END, StopViolation.STOP_COUNT));
    assertThat(cargo(route)).containsExactly("ore A>B 100", "gas B>C 100");
  }

  @Test
  void movingAStopAndBackRestoresThePlan() {
    RouteJob base = desk.plan(three, "A", "B", "C");

    RouteJob moved = desk.keep(base, "B", "A", "C");
    TradeRoute cut = routeOf(moved);
    TradeRoute back = routeOf(desk.keep(moved, "A", "B", "C"));

    assertThat(cargo(cut)).containsExactly("gas B>C 100");
    assertThat(changes(cut))
        .containsExactly("NOT_SELLABLE_AS_PLANNED ore A>B 100>0", "KEPT gas B>C 100>100");
    assertThat(cut.change().keptPlan()).isTrue();
    assertThat(cargo(back)).isEqualTo(cargo(routeOf(base)));
    assertThat(changes(back)).containsExactly("KEPT ore A>B 100>100", "KEPT gas B>C 100>100");
    assertThat(back.change().before()).isEqualTo(TradeRouteFigures.of(routeOf(base)));
  }

  @Test
  void aKeptPlanIsCutFromThePlanOfTheStepBefore() {
    RouteJob base = desk.plan(three, "A", "B", "C");
    RouteJob replanned = desk.replan(base, "A", "C", "B");

    assertThat(changes(routeOf(desk.keep(replanned, "C", "A", "B"))))
        .containsExactly("NOT_SELLABLE_AS_PLANNED ore A>C 100>0");
  }

  @Test
  void aKeptPlanShrinksToWhatFitsTheHold() {
    RouteWorld crossing =
        new RouteWorld()
            .terminals("A", "B", "C", "D")
            .sells("A", "ore", 100)
            .buys("B", "ore", 150)
            .sells("C", "gas", 200)
            .buys("D", "gas", 400)
            .ship(100, null);
    desk = new EditDesk(crossing);
    RouteJob base =
        marked(
            desk.plan(three, "A", "B", "C", "D"),
            new RouteMark(id("C"), id("gas"), TradeSide.PURCHASE, 60));

    assertThat(changes(routeOf(desk.keep(base, "A", "C", "B", "D"))))
        .containsExactly("REDUCED ore A>B 100>40", "KEPT gas C>D 60>60");
  }

  @Test
  void aRoundTripReturnsToItsFirstStop() {
    RouteWorld ring =
        new RouteWorld()
            .terminals("A", "B", "C")
            .sells("C", "ore", 100)
            .buys("A", "ore", 200)
            .buys("B", "ore", 150)
            .ship(100, null);
    desk = new EditDesk(ring);
    RouteJob base = desk.plan(RouteWorld.request(3, true), "A", "B", "C");

    TradeRoute route = routeOf(desk.replan(base, "B", "A", "C"));

    assertThat(cargo(routeOf(base))).containsExactly("ore C>A 100");
    assertThat(route.stops())
        .extracting(TradeRouteStop::terminalId)
        .containsExactly(id("B"), id("A"), id("C"), id("B"));
    assertThat(cargo(route)).containsExactly("ore C>B 100");
  }

  @Test
  void aSoldOutMarkTakesThePurchaseAndItsSaleOutAndStaysWithItsStop() {
    RouteJob base = desk.plan(three, "A", "B", "C");
    RouteMark mark = new RouteMark(id("A"), id("ore"), TradeSide.PURCHASE, 30);

    RouteJob marked = marked(base, mark);

    assertThat(changes(routeOf(marked)))
        .containsExactly("CHANGED ore A>B 100>30", "UNCHANGED gas B>C 100>100");
    assertThat(routeOf(marked).marks()).containsExactly(mark);
    assertThat(routeOf(desk.replan(marked)).marks()).containsExactly(mark);
    assertThat(cargo(routeOf(desk.replan(marked)))).contains("ore A>B 30");
    assertThat(routeOf(desk.replan(marked, "B", "C")).marks()).isEmpty();
    assertThat(
            cargo(routeOf(marked(base, new RouteMark(id("A"), id("ore"), TradeSide.PURCHASE, 0)))))
        .containsExactly("gas B>C 100");
    refuses(
        () -> marked(base, new RouteMark(id("E"), id("tin"), TradeSide.SALE, 0)),
        TradeRouteProblemCode.TRADE_ROUTE_MARK_INVALID);
  }

  @Test
  void anAppendedStopHoldsWhatWasLoadedBefore() {
    RouteJob base = desk.plan(three, "A", "B", "C");

    assertThat(changes(routeOf(desk.hold(base, "A", "B", "C", "D"))))
        .containsExactly("UNCHANGED ore A>B 100>100", "DROPPED gas B>C 100>0", "NEW gas B>D 0>100");
  }

  @Test
  void anAppendBeforeTheEndTerminalHoldsToo() {
    world.sells("A", "wax", 10).buys("D", "wax", 2_000);
    EditDesk holding = new EditDesk(world);
    RouteJob base = holding.plan(three.withEndTerminalId(id("C")), "A", "B", "C");

    assertThat(changes(routeOf(holding.replan(base, "A", "B", "D", "C"))))
        .contains("NEW wax A>D 0>100");
    assertThat(changes(routeOf(holding.hold(base, "A", "B", "D", "C"))))
        .contains("NEW ore A>D 0>100")
        .noneMatch(change -> change.contains("wax"));
    refuses(
        () -> holding.hold(base, "A", "B", "C", "D"),
        TradeRouteProblemCode.TRADE_ROUTE_HOLD_NOT_ALLOWED);
  }

  @ParameterizedTest
  @ValueSource(strings = {"A,D,B,C", "A,C,B,D", "A,B,C", "A,B,C,D,E"})
  void onlyOneAppendedStopHoldsTheCargo(String stops) {
    RouteJob base = desk.plan(three, "A", "B", "C");

    refuses(
        () -> desk.hold(base, stops.split(",", -1)),
        TradeRouteProblemCode.TRADE_ROUTE_HOLD_NOT_ALLOWED);
  }

  @ParameterizedTest
  @ValueSource(strings = {"A", "A,B,A", "A,B,C,D,E,A,B,C,D,E,A"})
  void aRouteNeedsDifferentStopsWithinItsLimit(String stops) {
    RouteJob base = desk.plan(three, "A", "B", "C");

    refuses(
        () -> desk.replan(base, stops.split(",", -1)),
        TradeRouteProblemCode.TRADE_ROUTE_STOPS_INVALID);
  }

  @Test
  void keptCargoNeedsABaseWithTheSameShips() {
    RouteEdit fresh = new RouteEdit(null, three, EditDesk.stops("A", "B"), null, null);
    RouteJob base = desk.plan(three, "A", "B", "C");
    world.ship(50, null);

    for (RouteCargoMode mode : List.of(RouteCargoMode.KEEP, RouteCargoMode.HOLD)) {
      refuses(() -> desk.replan(fresh, mode), TradeRouteProblemCode.TRADE_ROUTE_BASE_NOT_USABLE);
    }
    refuses(() -> desk.keep(base), TradeRouteProblemCode.TRADE_ROUTE_BASE_NOT_USABLE);
    assertThat(routeOf(desk.replan(base)).ships()).hasSize(2);
  }

  @Test
  void aListOrAMissingRouteIsNoBase() {
    RouteJob base = desk.plan(three, "A", "B", "C");
    RouteJob list = desk.candidates(EditDesk.onto(base), 3, false, null);

    refuses(() -> desk.replan(list, "A", "B"), TradeRouteProblemCode.TRADE_ROUTE_BASE_NOT_USABLE);
    refuses(
        () ->
            desk.replan(
                new RouteEdit(new RouteBase(base.id(), 1), null, null, null, null),
                RouteCargoMode.REPLAN),
        TradeRouteProblemCode.TRADE_ROUTE_BASE_NOT_USABLE);
  }

  @Test
  void aConvoyShowsEveryShipBeforeAndAfter() {
    world.ship(60, null);
    desk = new EditDesk(world);
    RouteJob base = desk.plan(three, "A", "B", "C");

    TradeRoute route = routeOf(desk.replan(base, "A", "C"));

    assertThat(route.change().before().profitPerShip()).hasSize(2);
    assertThat(route.change().lines())
        .last()
        .satisfies(line -> {
          assertThat(line.scuPerShipBefore()).containsExactly(0, 0);
          assertThat(line.scuPerShipAfter()).containsExactly(100, 60);
        });
    assertThat(route.lots().getFirst().scuPerShip()).containsExactly(100, 60);
  }

  @Test
  void theSameStopsWithOtherEditsAreOtherComputations() {
    RouteJob base = desk.plan(three, "A", "B", "C");
    Set<String> fingerprints = new HashSet<>();
    desk.replan(base);
    fingerprints.add(desk.lastFingerprint());
    desk.keep(base);
    fingerprints.add(desk.lastFingerprint());
    marked(base, new RouteMark(id("A"), id("ore"), TradeSide.PURCHASE, 30));
    fingerprints.add(desk.lastFingerprint());
    desk.replan(base, "B", "A", "C");
    fingerprints.add(desk.lastFingerprint());

    assertThat(fingerprints).hasSize(4);
  }

  private RouteJob marked(RouteJob base, RouteMark mark) {
    return desk.replan(
        new RouteEdit(new RouteBase(base.id(), 0), null, null, List.of(mark), null),
        RouteCargoMode.REPLAN);
  }

  private static void refuses(ThrowingCallable edit, TradeRouteProblemCode code) {
    assertThatThrownBy(edit)
        .isInstanceOfSatisfying(
            TradeRouteProblemException.class,
            problem -> assertThat(problem.getProblemCode()).isEqualTo(code));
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
    return route.change().lines().stream()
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
    return Stream.of("A", "B", "C", "D", "E", "F", "ore", "gas", "tin")
        .filter(name -> id(name).equals(id))
        .findFirst()
        .orElseThrow();
  }
}
