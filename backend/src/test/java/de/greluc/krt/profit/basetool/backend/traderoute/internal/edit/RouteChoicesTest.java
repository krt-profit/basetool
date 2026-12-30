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

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeOfferFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePrice;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCargoMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteEdit;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteEditStop;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobStatus;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteMark;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteTakenTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteAlternative;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteCandidate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteCandidates;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteFigures;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteOnwardHop;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteWorld;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteSettings;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.IntStream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * What a member can choose from while editing: terminals for a further stop, better stops and more
 * cargo (REQ-TRADE-044, REQ-TRADE-053 to REQ-TRADE-061).
 */
class RouteChoicesTest {

  /** Ore is bought at A, gas at B, tin at D; every one of them sells further on. */
  private final RouteWorld world =
      new RouteWorld()
          .terminals("A", "B", "C", "D", "E", "F")
          .sells("A", "ore", 100)
          .buys("B", "ore", 150)
          .sells("B", "gas", 200)
          .buys("C", "gas", 300)
          .buys("D", "gas", 400)
          .buys("D", "ore", 900)
          .sells("D", "tin", 50)
          .buys("E", "tin", 500)
          .buys("F", "ore", 110)
          .ship(100, null);

  private final RouteRequest three = RouteWorld.request(3, false);
  private final EditDesk desk = new EditDesk(world);

  @Test
  void aFurtherStopIsRankedWithItsRouteUpToHereAndWithTheNextFlight() {
    RouteJob base = desk.plan(three, "A", "B");

    TradeRouteCandidates found = choices(EditDesk.onto(base), 2, false, null);

    assertThat(found.now()).isEqualTo(TradeRouteFigures.of(routeOf(base)));
    assertThat(found.forced()).isEmpty();
    TradeRouteCandidate best = found.upToHere().getFirst();
    assertThat(best.stop().terminalName()).isEqualTo("D");
    assertThat(best.rank()).isEqualTo(1);
    assertThat(best.figures().profit()).isEqualByComparingTo("80000");
    assertThat(found.withOnwardFlight()).isNotEmpty();
    TradeRouteOnwardHop next = found.withOnwardFlight().getFirst().onward();
    assertThat(next).isNotNull();
    assertThat(next.terminalName()).isEqualTo("E");
    assertThat(next.profit()).isEqualByComparingTo("45000");
    assertThat(next.cargo()).containsExactly(new TradeRouteOnwardHop.Cargo(id("tin"), "tin", 100));
    assertThat(best.changedLines()).isEqualTo(1);
  }

  @Test
  void theFiguresOfACandidateAreThoseTheChoiceYields() {
    RouteJob base = desk.plan(three, "A", "B", "C");

    for (boolean hold : List.of(true, false)) {
      TradeRouteCandidate chosen =
          choices(EditDesk.onto(base), 3, hold, null).upToHere().getFirst();
      String name = chosen.stop().terminalName();
      RouteJob next =
          hold ? desk.hold(base, "A", "B", "C", name) : desk.replan(base, "A", "B", "C", name);

      assertThat(chosen.figures()).isEqualTo(TradeRouteFigures.of(routeOf(next)));
      assertThat(chosen.stop().trades()).isEqualTo(routeOf(next).stops().getLast().trades());
    }
  }

  @Test
  void holdingTheCargoMovesOnlyTheSalesOfTheFormerLastStop() {
    RouteJob base = desk.plan(three, "A", "B", "C");

    TradeRouteCandidate held = named(choices(EditDesk.onto(base), 3, true, null).upToHere(), "D");
    TradeRouteCandidate planned =
        named(choices(EditDesk.onto(base), 3, false, null).upToHere(), "D");

    assertThat(held.movedSales())
        .singleElement()
        .satisfies(line -> {
          assertThat(line.commodityName()).isEqualTo("gas");
          assertThat(line.buyTerminalName()).isEqualTo("B");
          assertThat(line.scuAfter()).isEqualTo(100);
        });
    assertThat(held.figures().profit()).isEqualByComparingTo("25000");
    assertThat(planned.figures().profit()).isEqualByComparingTo("80000");
    assertThat(planned.changedLines()).isEqualTo(2);
  }

  @Test
  void theNextFlightIsLeftOutWhereNoneCanFollow() {
    RouteJob base = desk.plan(three, "A", "B");
    RouteJob ring = desk.plan(RouteWorld.request(3, true), "A", "B");
    RouteJob ended = desk.plan(three.withEndTerminalId(id("B")), "A", "B");

    assertThat(choices(EditDesk.onto(base), 1, false, null).withOnwardFlight()).isNull();
    assertThat(choices(EditDesk.onto(ring), 2, false, null).withOnwardFlight()).isNull();
    assertThat(choices(EditDesk.onto(ended), 1, false, null).withOnwardFlight()).isNull();
  }

  @Test
  void aRouteIsBuiltFromItsStartTerminal() {
    RouteEdit nothing =
        new RouteEdit(null, three.withStartTerminalId(id("A")), List.of(), null, null);
    RouteEdit nowhere = new RouteEdit(null, three, List.of(), null, null);

    TradeRouteCandidates found = choices(nothing, 1, false, null);

    assertThat(found.now()).isNull();
    assertThat(found.upToHere())
        .extracting(candidate -> candidate.stop().terminalName())
        .containsExactly("D", "B", "F");
    refuses(
        () -> desk.candidates(nowhere, 1, false, null),
        TradeRouteProblemCode.TRADE_ROUTE_BUILD_START_INVALID);
  }

  @Test
  void missingForcedTerminalsAreShownHoweverTheyRank() {
    RouteRequest forcing = three.withForcedTerminalIds(Set.of(id("B"), id("E"), id("F")));
    RouteJob base = desk.plan(forcing, "A", "B");

    TradeRouteCandidates found = choices(EditDesk.onto(base), 2, false, null);

    assertThat(found.forced())
        .extracting(candidate -> candidate.stop().terminalName())
        .containsExactlyInAnyOrder("E", "F");
    assertThat(named(found.forced(), "E").rank()).isNull();
  }

  @Test
  void aForcedTerminalWithNothingButExpiredPricesSaysSo() {
    Instant expired = RouteWorld.NOW.minus(Duration.ofDays(16));
    TradePrice ten = TradePrice.of(BigDecimal.TEN, null);
    world
        .terminals("G")
        .reports(
            new TradeOfferFacts(id("G"), id("ore"), null, null, null, ten, 500L, null, 3, expired))
        .reports(
            new TradeOfferFacts(id("F"), id("gas"), null, null, null, ten, 500L, null, 3, expired));
    EditDesk later = new EditDesk(world);
    RouteRequest forcing = three.withForcedTerminalIds(Set.of(id("F"), id("G")));
    RouteEdit edit = EditDesk.onto(later.plan(forcing, "A", "B"));

    List<TradeRouteCandidate> forced =
        Objects.requireNonNull(
                Objects.requireNonNull(later.candidates(edit, 2, false, null).result())
                    .candidates())
            .forced();

    assertThat(named(forced, "G").pricesExpired()).isTrue();
    assertThat(named(forced, "G").stop().trades()).isEmpty();
    assertThat(named(forced, "F").pricesExpired()).isFalse();
  }

  @Test
  void unsoldCargoAsksForItsBuyersOnly() {
    RouteJob base = desk.plan(three, "A", "B", "C");

    assertThat(choices(EditDesk.onto(base), 2, false, "gas").upToHere())
        .extracting(candidate -> candidate.stop().terminalName())
        .containsExactly("D");
  }

  @Test
  void aPositionOutsideTheRouteIsRefused() {
    RouteJob base = desk.plan(three, "A", "B");

    refuses(
        () -> desk.candidates(EditDesk.onto(base), 3, false, null),
        TradeRouteProblemCode.TRADE_ROUTE_POSITION_INVALID);
    refuses(
        () -> desk.alternatives(EditDesk.onto(base), 2),
        TradeRouteProblemCode.TRADE_ROUTE_POSITION_INVALID);
    refuses(
        () -> desk.candidates(EditDesk.onto(base), 1, true, null),
        TradeRouteProblemCode.TRADE_ROUTE_HOLD_NOT_ALLOWED);
  }

  @Test
  void aRouteAtItsLimitTakesNoFurtherStop() {
    TradeRouteProperties limited = TradeRouteSettings.withLimits(2, 3);
    EditDesk short3 = new EditDesk(world, limited);
    RouteRequest two = RouteWorld.request(2, false);
    RouteJob base = short3.plan(two, "A", "B", "C");

    refuses(
        () -> short3.candidates(EditDesk.onto(base), 3, false, null),
        TradeRouteProblemCode.TRADE_ROUTE_STOPS_INVALID);
    assertThat(
            Objects.requireNonNull(
                    short3
                        .candidates(EditDesk.onto(short3.plan(two, "A", "B")), 2, false, null)
                        .result()
                        .candidates())
                .withOnwardFlight())
        .isNull();
    refuses(
        () -> short3.optimise(EditDesk.onto(base)),
        TradeRouteProblemCode.TRADE_ROUTE_N_ABOVE_SEARCH_LIMIT);
  }

  @Test
  void anEarlierRequestForMoreStopsThanASearchPlansTodayIsLoweredToThem() {
    EditDesk today = new EditDesk(world, TradeRouteSettings.withLimits(3, 10));
    RouteRequest five = RouteWorld.request(5, false);
    RouteJob base = today.plan(five, "A", "B");

    RouteJob better = today.optimise(EditDesk.onto(base));
    RouteJob stored = today.optimise(five, routeOf(base));

    assertThat(terminals(routeOf(better))).hasSize(3);
    assertThat(better.request().maxStops()).isEqualTo(3);
    assertThat(terminals(routeOf(stored))).hasSize(3);
    assertThat(routeOf(today.replan(base, "A", "D")).stops()).isNotEmpty();
  }

  @Test
  void pinnedStopsKeepTheirPlacesWhileTheRestIsSearched() {
    RouteJob base = desk.plan(three, "A", "B", "C");
    RouteEdit pinned =
        new RouteEdit(
            new RouteBase(base.id(), 0),
            null,
            List.of(
                new RouteEditStop(id("A"), null),
                new RouteEditStop(id("B"), true),
                new RouteEditStop(id("C"), null)),
            null,
            null);

    TradeRoute free = routeOf(desk.optimise(EditDesk.onto(base)));
    TradeRoute held = routeOf(desk.optimise(pinned));

    assertThat(terminals(free)).containsExactly("A", "D", "E");
    assertThat(terminals(held).get(1)).isEqualTo("B");
    assertThat(terminals(held)).containsExactly("A", "B", "D");
    assertThat(held.stops()).extracting(TradeRouteStop::pinned).containsExactly(false, true, false);
    assertThat(held.change()).isNotNull();
    assertThat(held.profit()).isGreaterThan(routeOf(base).profit());
  }

  @Test
  void aStoredRouteIsSearchedAroundItsPinnedStopsWithAnotherRequest() {
    TradeRoute stored = routeOf(desk.plan(three, "A", "B", "C"));

    TradeRoute held = routeOf(desk.optimise(three, stored, "B"));
    TradeRoute free = routeOf(desk.optimise(three, stored));

    assertThat(terminals(held)).containsExactly("A", "B", "D");
    assertThat(held.stops()).extracting(TradeRouteStop::pinned).containsExactly(false, true, false);
    assertThat(terminals(free)).containsExactly("A", "D", "E");
  }

  @Test
  void aRemovedForcedTerminalIsNotForcedAgain() {
    RouteRequest forcing = three.withForcedTerminalIds(Set.of(id("F")));
    RouteJob base = desk.plan(forcing, "A", "B", "F");

    TradeRoute better = routeOf(desk.optimise(EditDesk.onto(desk.replan(base, "A", "B"))));

    assertThat(terminals(routeOf(desk.optimise(EditDesk.onto(base))))).contains("F");
    assertThat(terminals(better)).doesNotContain("F");
  }

  @Test
  void aRemovedStopStaysOffTheSearchForBetterStopsUntilItIsWantedAgain() {
    RouteJob base = desk.plan(three, "A", "B", "D");
    RouteJob without = desk.replan(base, "A", "B");

    TradeRoute better = routeOf(desk.optimise(EditDesk.onto(without)));

    assertThat(terminals(routeOf(desk.optimise(EditDesk.onto(base))))).contains("D");
    assertThat(terminals(better)).doesNotContain("D");
    assertThat(better.removedTerminalIds()).containsExactly(id("D"));
    assertThat(terminals(routeOf(desk.optimise(allowing(without))))).contains("D");
    RouteJob again = desk.replan(without, "A", "B", "D");
    assertThat(routeOf(again).removedTerminalIds()).isEmpty();
  }

  @Test
  void whatWasRemovedStaysOffWithoutABaseAndAsLongAsTheRequestDoesNotNameIt() {
    RouteEdit expired = new RouteEdit(null, three, EditDesk.stops("A", "B"), null, Set.of(id("D")));
    RouteJob without = desk.replan(expired, RouteCargoMode.REPLAN);
    RouteRequest naming = three.withForcedTerminalIds(Set.of(id("D")));
    RouteEdit named = new RouteEdit(new RouteBase(without.id(), 0), naming, null, null, null);

    assertThat(terminals(routeOf(desk.optimise(EditDesk.onto(without))))).doesNotContain("D");
    assertThat(terminals(routeOf(desk.optimise(named)))).contains("D");
  }

  private static RouteEdit allowing(RouteJob base) {
    return new RouteEdit(new RouteBase(base.id(), 0), null, null, null, Set.of());
  }

  @Test
  void freedRoomTakesWhatElseSells() {
    world.sells("A", "wax", 10).buys("B", "wax", 40).sells("A", "salt", 10).buys("B", "salt", 30);
    EditDesk full = new EditDesk(world);
    RouteJob base = full.plan(three, "A", "B");
    RouteMark mark = new RouteMark(id("A"), id("ore"), TradeSide.PURCHASE, 60);
    RouteEdit marked = new RouteEdit(new RouteBase(base.id(), 0), null, null, List.of(mark), null);

    List<TradeRouteAlternative> found =
        Objects.requireNonNull(full.alternatives(marked, 0).result()).alternatives();

    assertThat(found)
        .extracting(TradeRouteAlternative::commodityName, TradeRouteAlternative::scu)
        .containsExactly(tuple("wax", 40), tuple("salt", 40));
    RouteJob cut = full.replan(marked, RouteCargoMode.KEEP);
    assertThat(routeOf(full.take(cut, taken("wax", 25), taken("salt", 15))).lots())
        .extracting(lot -> lot.scuPerShip().getFirst())
        .containsExactlyInAnyOrder(60, 25, 15);
    TradeRouteResult tooMuch =
        Objects.requireNonNull(full.take(cut, taken("wax", 25), taken("salt", 16)).result());
    assertThat(tooMuch.refusal()).isEqualTo(TradeRouteProblemCode.TRADE_ROUTE_PATH_NOT_FITTING);
    assertThat(tooMuch.routes()).isEmpty();
    refuses(
        () -> full.take(cut, new RouteTakenTrade(id("wax"), 0, 99, 1)),
        TradeRouteProblemCode.TRADE_ROUTE_PATH_NOT_FITTING);
    refuses(
        () -> full.take(cut, new RouteTakenTrade(id("gas"), 0, 1, 1)),
        TradeRouteProblemCode.TRADE_ROUTE_PATH_NOT_FITTING);
  }

  @Test
  void aRemovedTerminalNobodyKnowsIsNotKept() {
    RouteJob base = desk.plan(three, "A", "B");
    RouteEdit edit =
        new RouteEdit(
            new RouteBase(base.id(), 0), null, null, null, Set.of(id("C"), id("nowhere")));

    assertThat(routeOf(desk.replan(edit, RouteCargoMode.REPLAN)).removedTerminalIds())
        .containsExactly(id("C"));
  }

  @Test
  void aStoppedEditStepAnswersWithWhatItHas() {
    RouteWorld fuller =
        new RouteWorld()
            .terminals("A", "B")
            .sells("A", "ore", 100)
            .buys("B", "ore", 150)
            .sells("A", "wax", 100)
            .buys("B", "wax", 140)
            .ship(10, null);
    EditDesk stopped = new EditDesk(fuller);
    RouteMark soldOut = new RouteMark(id("A"), id("ore"), TradeSide.PURCHASE, 0);
    RouteEdit marked =
        new RouteEdit(
            new RouteBase(stopped.plan(three, "A", "B").id(), 0),
            null,
            null,
            List.of(soldOut),
            null);
    assertThat(Objects.requireNonNull(stopped.alternatives(marked, 0).result()).alternatives())
        .hasSize(1);

    stopped.stopFromNowOn();
    RouteJob none = stopped.alternatives(marked, 0);
    RouteJob planned = stopped.replan(marked, RouteCargoMode.REPLAN);

    assertThat(none.status()).isEqualTo(RouteJobStatus.DEADLINE);
    assertThat(Objects.requireNonNull(none.result()).alternatives()).isEmpty();
    assertThat(planned.status()).isEqualTo(RouteJobStatus.DEADLINE);
    assertThat(routeOf(planned).lots()).hasSize(1);
  }

  @ParameterizedTest
  @ValueSource(ints = {1, 3})
  void shipsThatKeepTheirWholeHoldFreeTradeNothing(int ships) {
    RouteWorld reserved =
        new RouteWorld().terminals("A", "B", "C").sells("A", "ore", 100).buys("B", "ore", 150);
    IntStream.range(0, ships).forEach(_ -> reserved.ship(0, 1_000L));
    EditDesk idle = new EditDesk(reserved);
    RouteJob base = idle.plan(three, "A", "B");

    assertThat(routeOf(base).lots()).isEmpty();
    assertThat(routeOf(idle.keep(base)).lots()).isEmpty();
    assertThat(
            Objects.requireNonNull(idle.alternatives(EditDesk.onto(base), 0).result())
                .alternatives())
        .isEmpty();
    assertThat(Objects.requireNonNull(idle.take(base, taken("ore", 1)).result()).refusal())
        .isEqualTo(TradeRouteProblemCode.TRADE_ROUTE_PATH_NOT_FITTING);
    assertThat(routeOf(idle.optimise(EditDesk.onto(base))).lots()).isEmpty();
  }

  private static RouteTakenTrade taken(String commodity, int scu) {
    return new RouteTakenTrade(id(commodity), 0, 1, scu);
  }

  private TradeRouteCandidates choices(
      RouteEdit edit, int position, boolean hold, @Nullable String sold) {
    return Objects.requireNonNull(
        Objects.requireNonNull(desk.candidates(edit, position, hold, sold).result()).candidates());
  }

  private static TradeRouteCandidate named(List<TradeRouteCandidate> found, String terminal) {
    return found.stream()
        .filter(candidate -> candidate.stop().terminalName().equals(terminal))
        .findFirst()
        .orElseThrow();
  }

  private static List<String> terminals(TradeRoute route) {
    return route.stops().stream().map(TradeRouteStop::terminalName).toList();
  }

  private static void refuses(ThrowingCallable edit, TradeRouteProblemCode code) {
    assertThatThrownBy(edit)
        .isInstanceOfSatisfying(
            TradeRouteProblemException.class,
            problem -> assertThat(problem.getProblemCode()).isEqualTo(code));
  }
}
