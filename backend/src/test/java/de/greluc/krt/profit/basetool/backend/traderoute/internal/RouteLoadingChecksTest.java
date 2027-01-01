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

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeOfferFacts;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeLoadingAdvice;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeLoadingConcern;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RoutePacking;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.Underway;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.BoxMix;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.LoadingJob;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.PlannedStop;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.RouteLot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.ShipHandling;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Checks packing evidence and handling advice for the selected route. */
class RouteLoadingChecksTest {
  private static final UUID FROM = UUID.randomUUID();
  private static final UUID TO = UUID.randomUUID();
  private static final UUID ORE = UUID.randomUUID();
  private static final List<PlannedStop> STOPS = List.of(stop(FROM), stop(TO));
  private static final List<Integer> LARGE = List.of(8, 16);
  private static final RouteShip SHIP =
      ship(LARGE, new RoutePacking(RoutePacking.Hold.CURRENT, true, null, List.of()));
  private static final List<PlannedStop> TIMED =
      handling(LoadingMode.AUTO_LOAD, LoadingMode.FREIGHT_ELEVATOR);

  @Test
  @DisplayName("a reachable whole quantity can need a different mix than the time assumes")
  void checksNonGreedyPacking() {
    List<Integer> sizes = List.of(24, 32);
    var ship = ship(sizes, SHIP.packing());
    var advice = checks(sizes, sizes, 32).check(TIMED, List.of(lot(48)), List.of(ship));
    assertThat(advice)
        .allSatisfy(atStop ->
            assertThat(atStop)
                .containsExactly(
                    new TradeLoadingAdvice(1, ORE, TradeLoadingConcern.BOX_TIME, null, null)));
    assertThat(WholeBoxes.upTo(48, Set.of(24, 32))).isEqualTo(48);
    assertThat(WholeBoxes.upTo(55, Set.of(24, 32))).isEqualTo(48);
    assertThat(WholeBoxes.upTo(56, Set.of(24, 32))).isEqualTo(56);
    assertThat(WholeBoxes.upTo(1_000_000, Set.of(24, 32))).isEqualTo(1_000_000);
  }

  @Test
  @DisplayName("the common sizes apply to each ship's own share on both ends")
  void checksShares() {
    var advice =
        checks(List.of(1, 8, 16), LARGE, 16)
            .check(STOPS, List.of(lot(462, 0, 16)), List.of(SHIP, SHIP, SHIP));
    assertThat(advice)
        .allSatisfy(atStop ->
            assertThat(atStop)
                .containsExactly(
                    new TradeLoadingAdvice(1, ORE, TradeLoadingConcern.PARTIAL_BOX, 462, 456)));
  }

  @Test
  @DisplayName("a missing report differs from conflicting offers, ships, grids and terminal limits")
  void distinguishesEvidence() {
    assertThat(concerns(checks(null, LARGE, 16), SHIP))
        .containsExactly(TradeLoadingConcern.BOXES_UNKNOWN);
    assertThat(concerns(checks(LARGE, null, 16), SHIP))
        .containsExactly(TradeLoadingConcern.BOXES_UNKNOWN);
    assertThat(concerns(checks(LARGE, LARGE, null), SHIP))
        .containsExactly(TradeLoadingConcern.BOXES_UNKNOWN);
    assertThat(concerns(checks(List.of(8), List.of(16), 16), SHIP))
        .containsExactly(TradeLoadingConcern.BOXES_INCOMPATIBLE);
    assertThat(concerns(checks(LARGE, LARGE, 4), SHIP))
        .containsExactly(TradeLoadingConcern.BOXES_INCOMPATIBLE);
    assertThat(concerns(checks(LARGE, LARGE, 16), ship(List.of(1), SHIP.packing())))
        .containsExactly(TradeLoadingConcern.BOXES_INCOMPATIBLE);
    var guessed = new RoutePacking(RoutePacking.Hold.ESTIMATED, true, null, List.of());
    assertThat(concerns(checks(LARGE, LARGE, 16), ship(List.of(1), guessed)))
        .containsExactly(TradeLoadingConcern.BOXES_UNKNOWN);
    var small = new RoutePacking(RoutePacking.Hold.CURRENT, true, List.of(1), List.of());
    assertThat(concerns(checks(LARGE, LARGE, 16), ship(LARGE, small)))
        .containsExactly(TradeLoadingConcern.BOXES_INCOMPATIBLE);
    assertThat(concerns(checks(LARGE, LARGE, 16), SHIP)).isEmpty();
    assertThat(concerns(checks(LARGE, LARGE, 8), SHIP))
        .containsExactly(TradeLoadingConcern.BOX_TIME);
  }

  @Test
  @DisplayName("a sale of cargo already aboard has no purchase-side packaging evidence")
  void handlesCargoAboard() {
    var advice =
        checks(LARGE, LARGE, 16)
            .check(List.of(stop(Underway.ABOARD), stop(TO)), List.of(lot(16)), List.of(SHIP));
    assertThat(advice.getLast())
        .extracting(TradeLoadingAdvice::concern)
        .containsExactly(TradeLoadingConcern.BOXES_UNKNOWN);
  }

  @Test
  @DisplayName("only the ship that actually uses a dock needs dock evidence")
  void checksDockUse() {
    var dock =
        new LoadingJob(LoadingMode.LOADING_DOCK, new BoxMix(Map.of(8, 1)), 10, null, Set.of());
    var hand = new LoadingJob(LoadingMode.FREIGHT_ELEVATOR, dock.boxes(), 20, null, Set.of());
    var no = ship(LARGE, new RoutePacking(RoutePacking.Hold.CURRENT, false, null, List.of()));
    var unknown = ship(LARGE, new RoutePacking(RoutePacking.Hold.CURRENT, null, null, List.of()));
    var stop =
        stop(
            TO,
            new ShipHandling(null, hand),
            new ShipHandling(null, dock),
            new ShipHandling(dock, null),
            new ShipHandling(null, dock));
    var advice =
        checks(LARGE, LARGE, 16).check(List.of(stop), List.of(), List.of(no, no, unknown, SHIP));
    assertThat(advice.getFirst())
        .containsExactly(
            new TradeLoadingAdvice(2, null, TradeLoadingConcern.DOCK_CONFLICT, null, null),
            new TradeLoadingAdvice(3, null, TradeLoadingConcern.DOCK_UNKNOWN, null, null));
  }

  @Test
  @DisplayName("a dock transfer does not depend on the assumed box mix at either end")
  void checksTheTimedSideOnly() {
    var checks = checks(LARGE, LARGE, 8);
    var dock = LoadingMode.LOADING_DOCK;
    var both = handling(dock, dock);
    var freight = List.of(lot(16));
    var ships = List.of(SHIP);
    assertThat(checks.check(both, freight, ships))
        .allSatisfy(atStop -> assertThat(atStop).isEmpty());
    assertThat(checks.check(handling(dock, LoadingMode.AUTO_LOAD), freight, ships))
        .allSatisfy(atStop -> assertThat(atStop).isEmpty());
    var timedBuy = checks.check(handling(LoadingMode.FREIGHT_ELEVATOR, dock), freight, ships);
    assertThat(timedBuy.getFirst())
        .extracting(TradeLoadingAdvice::concern)
        .containsExactly(TradeLoadingConcern.BOX_TIME);
    assertThat(timedBuy.getLast()).isEmpty();
    var timedSale =
        checks(List.of(8), LARGE, 16).check(handling(dock, LoadingMode.AUTO_LOAD), freight, ships);
    assertThat(timedSale.getFirst()).isEmpty();
    assertThat(timedSale.getLast())
        .extracting(TradeLoadingAdvice::concern)
        .containsExactly(TradeLoadingConcern.BOX_TIME);
    assertThat(checks(List.of(16), List.of(8), 16).check(both, freight, ships))
        .allSatisfy(atStop ->
            assertThat(atStop)
                .extracting(TradeLoadingAdvice::concern)
                .containsExactly(TradeLoadingConcern.BOXES_INCOMPATIBLE));
  }

  @Test
  @DisplayName("a split purchase sums the whole boxes of two identical sales")
  void checksSplitQuantities() {
    var advice = splitSale(4);
    assertThat(advice.getFirst())
        .containsExactly(new TradeLoadingAdvice(1, ORE, TradeLoadingConcern.PARTIAL_BOX, 12, 8));
    assertThat(advice.subList(1, 3))
        .allSatisfy(atStop ->
            assertThat(atStop)
                .containsExactly(
                    new TradeLoadingAdvice(1, ORE, TradeLoadingConcern.PARTIAL_BOX, 6, 4)));
  }

  @Test
  @DisplayName("a sale without a common box size stays in the split purchase total")
  void countsTheIncompatibleSale() {
    var advice = splitSale(8);
    var incompatible =
        new TradeLoadingAdvice(1, ORE, TradeLoadingConcern.BOXES_INCOMPATIBLE, null, null);
    assertThat(advice.getFirst())
        .containsExactly(
            incompatible, new TradeLoadingAdvice(1, ORE, TradeLoadingConcern.PARTIAL_BOX, 12, 4));
    assertThat(advice.get(1)).containsExactly(incompatible);
    assertThat(advice.getLast())
        .containsExactly(new TradeLoadingAdvice(1, ORE, TradeLoadingConcern.PARTIAL_BOX, 6, 4));
  }

  @Test
  @DisplayName("a shared purchase timed as one large box must serve two separate sales")
  void checksCombinedHandling() {
    LoadingJob load =
        new LoadingJob(LoadingMode.AUTO_LOAD, new BoxMix(Map.of(16, 1)), 20, null, Set.of());
    List<PlannedStop> stops =
        List.of(stop(FROM, new ShipHandling(null, load)), stop(TO), stop(FROM));
    RouteLot later = new RouteLot(ORE, 0, 2, List.of(8), 0, 1);
    List<List<TradeLoadingAdvice>> advice =
        checks(LARGE, LARGE, 16).check(stops, List.of(lot(8), later), List.of(SHIP));
    assertThat(advice.getFirst())
        .extracting(TradeLoadingAdvice::concern)
        .containsExactly(TradeLoadingConcern.BOX_TIME);
    LoadingJob dock = new LoadingJob(LoadingMode.LOADING_DOCK, load.boxes(), 10, null, Set.of());
    var dockStops = List.of(stop(FROM, new ShipHandling(null, dock)), stop(TO), stop(FROM));
    assertThat(checks(LARGE, LARGE, 16).check(dockStops, List.of(lot(8), later), List.of(SHIP)))
        .allSatisfy(atStop -> assertThat(atStop).isEmpty());
  }

  @Test
  @DisplayName("two lots compete for the same suitable grid only while both are aboard")
  void checksSharedGrids() {
    RoutePacking evidence =
        new RoutePacking(
            RoutePacking.Hold.CURRENT,
            true,
            null,
            List.of(new RoutePacking.Grid(9, LARGE), new RoutePacking.Grid(7, List.of(1))));
    var ship = ship(LARGE, evidence);
    var checks = checks(LARGE, LARGE, 16);
    var advice = checks.check(STOPS, List.of(lot(8), lot(8)), List.of(ship));
    assertThat(advice.getFirst())
        .extracting(TradeLoadingAdvice::concern)
        .containsExactly(TradeLoadingConcern.GRID_SPACE);
    var back = new RouteLot(ORE, 1, 2, List.of(8), 0, 1);
    var returnTrip =
        checks.check(
            List.of(stop(FROM), stop(TO), stop(FROM)), List.of(lot(8), back), List.of(ship));
    assertThat(returnTrip).allSatisfy(atStop -> assertThat(atStop).isEmpty());
  }

  @Test
  @DisplayName("the full hold can fit even when the time model assumes one large box too many")
  void checksBoxCountPerGrid() {
    List<Integer> sizes = List.of(1, 2, 4, 8, 16);
    List<RoutePacking.Grid> grids = new ArrayList<>();
    for (int count = 0; count < 16; count++) {
      grids.add(new RoutePacking.Grid(64, sizes));
    }
    grids.add(new RoutePacking.Grid(140, sizes));
    grids.add(new RoutePacking.Grid(144, sizes));
    grids.add(new RoutePacking.Grid(12, sizes));
    grids.add(new RoutePacking.Grid(4, sizes));
    grids.add(new RoutePacking.Grid(2, sizes));
    var ship = ship(sizes, new RoutePacking(RoutePacking.Hold.CURRENT, true, sizes, grids));
    var checks = checks(sizes, sizes, 16);
    var advice = checks.check(TIMED, List.of(lot(1326)), List.of(ship));
    var dock = handling(LoadingMode.LOADING_DOCK, LoadingMode.LOADING_DOCK);
    assertThat(checks.check(dock, List.of(lot(1326)), List.of(ship)))
        .allSatisfy(atStop -> assertThat(atStop).isEmpty());
    assertThat(advice.getFirst())
        .extracting(TradeLoadingAdvice::concern)
        .containsExactly(TradeLoadingConcern.BOX_TIME);
  }

  @Test
  @DisplayName("a frozen hold warns about missing grids even when the box sizes still fit")
  void checksFrozenHold() {
    var current =
        ship(
            List.of(8),
            new RoutePacking(
                RoutePacking.Hold.CURRENT,
                true,
                null,
                List.of(
                    new RoutePacking.Grid(8, List.of(8)), new RoutePacking.Grid(8, List.of(1)))));
    var frozen =
        ship(List.of(8), new RoutePacking(RoutePacking.Hold.FROZEN, true, null, List.of()));
    var checks = checks(List.of(8), List.of(8), 8);
    var stops = handling(LoadingMode.LOADING_DOCK, LoadingMode.LOADING_DOCK);
    assertThat(checks.check(stops, List.of(lot(16)), List.of(current)).getFirst())
        .extracting(TradeLoadingAdvice::concern)
        .containsExactly(TradeLoadingConcern.GRID_SPACE);
    assertThat(checks.check(stops, List.of(lot(16)), List.of(frozen)))
        .allSatisfy(atStop ->
            assertThat(atStop)
                .extracting(TradeLoadingAdvice::concern)
                .containsExactly(TradeLoadingConcern.GRID_UNKNOWN));
  }

  private static List<List<TradeLoadingAdvice>> splitSale(int firstSize) {
    UUID last = UUID.randomUUID();
    List<Integer> sizes = List.of(4);
    RouteLot later = new RouteLot(ORE, 0, 2, List.of(6), 0, 1);
    var checks =
        new RouteLoadingChecks(
            List.of(offer(FROM, sizes), offer(TO, List.of(firstSize)), offer(last, sizes)),
            Map.of(FROM, terminal(FROM, 8), TO, terminal(TO, 8), last, terminal(last, 8)));
    return checks.check(
        List.of(stop(FROM), stop(TO), stop(last)),
        List.of(lot(6), later),
        List.of(ship(sizes, SHIP.packing())));
  }

  private static List<PlannedStop> handling(LoadingMode buy, LoadingMode sell) {
    var load = new LoadingJob(buy, new BoxMix(Map.of(16, 1)), 10, null, Set.of());
    var unload = new LoadingJob(sell, new BoxMix(Map.of(8, 2)), 10, null, Set.of());
    return List.of(
        stop(FROM, new ShipHandling(null, load)), stop(TO, new ShipHandling(unload, null)));
  }

  private static List<TradeLoadingConcern> concerns(RouteLoadingChecks checks, RouteShip ship) {
    return checks.check(TIMED, List.of(lot(16)), List.of(ship)).getFirst().stream()
        .map(TradeLoadingAdvice::concern)
        .toList();
  }

  private static RouteShip ship(List<Integer> sizes, RoutePacking packing) {
    return new RouteShip(UUID.randomUUID(), 1326, null, true, sizes, packing);
  }

  private static PlannedStop stop(UUID terminal, ShipHandling... ships) {
    return new PlannedStop(terminal, List.of(), List.of(ships), 0, 0);
  }

  private static RouteLot lot(Integer... shares) {
    return new RouteLot(ORE, 0, 1, List.of(shares), 0, 1);
  }

  private static RouteLoadingChecks checks(List<Integer> from, List<Integer> to, Integer largest) {
    return new RouteLoadingChecks(
        List.of(offer(FROM, from), offer(TO, to)),
        Map.of(FROM, terminal(FROM, 32), TO, terminal(TO, largest)));
  }

  private static TradeOfferFacts offer(UUID terminal, List<Integer> sizes) {
    return new TradeOfferFacts(
        terminal, ORE, null, null, null, null, null, null, null, null, sizes);
  }

  private static RouteTerminal terminal(UUID id, Integer largest) {
    return new RouteTerminal(
        id,
        null,
        null,
        LocationKind.OTHER,
        Set.of(LoadingMode.LOADING_DOCK),
        largest,
        false,
        null,
        null);
  }
}
