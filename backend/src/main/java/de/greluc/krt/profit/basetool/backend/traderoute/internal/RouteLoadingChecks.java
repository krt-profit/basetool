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

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeOfferFacts;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequestLimits;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeLoadingAdvice;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeLoadingConcern;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RoutePacking;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.LoadingJob;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.LoadingTimes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.PlannedStop;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.RouteLot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.ShipHandling;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Checks the ships' actual loads once the routes are ranked (REQ-TRADE-015). */
final class RouteLoadingChecks {
  /** One market row, whose packaging applies to both sides of the quote. */
  private record Offer(@NotNull UUID terminal, @NotNull UUID commodity) {}

  private final Map<Offer, List<Integer>> sizes = new HashMap<>();
  private final Map<UUID, RouteTerminal> terminals;

  RouteLoadingChecks(
      @NotNull List<TradeOfferFacts> prices, @NotNull Map<UUID, RouteTerminal> terminals) {
    this.terminals = terminals;
    for (TradeOfferFacts price : prices) {
      if (price.containerSizes() != null) {
        sizes.put(new Offer(price.terminalId(), price.commodityId()), price.containerSizes());
      }
    }
  }

  @NotNull
  List<List<TradeLoadingAdvice>> check(
      @NotNull List<PlannedStop> stops,
      @NotNull List<RouteLot> lots,
      @NotNull List<RouteShip> ships) {
    List<Set<TradeLoadingAdvice>> advice = new ArrayList<>();
    for (PlannedStop stop : stops) {
      Set<TradeLoadingAdvice> here = new LinkedHashSet<>();
      for (int i = 0; i < stop.ships().size(); i++) {
        if (stop.ships().get(i).jobs().noneMatch(job -> job.mode() == LoadingMode.LOADING_DOCK)) {
          continue;
        }
        Boolean dock = ships.get(i).packing().loadingDock();
        if (!Boolean.TRUE.equals(dock)) {
          here.add(
              new TradeLoadingAdvice(
                  i + 1,
                  null,
                  dock == null
                      ? TradeLoadingConcern.DOCK_UNKNOWN
                      : TradeLoadingConcern.DOCK_CONFLICT,
                  null,
                  null));
        }
      }
      advice.add(here);
    }
    for (int ship = 0; ship < ships.size(); ship++) {
      List<Freight> freight = new ArrayList<>();
      for (RouteLot lot : lots) {
        int scu = lot.scuPerShip().get(ship);
        if (scu > 0) {
          freight.add(checkLot(stops, advice, lot, ships.get(ship), ship + 1, scu));
        }
      }
      checkTransfers(stops, ship, freight, advice);
      checkGrids(ships.get(ship).packing().grids(), ship + 1, freight, advice);
    }
    return advice.stream().map(List::copyOf).toList();
  }

  @NotNull
  private Freight checkLot(
      @NotNull List<PlannedStop> stops,
      @NotNull List<Set<TradeLoadingAdvice>> advice,
      @NotNull RouteLot lot,
      @NotNull RouteShip ship,
      int number,
      int scu) {
    Set<Integer> allowed =
        IntStream.rangeClosed(1, RouteRequestLimits.LARGEST_CONTAINER_SCU)
            .boxed()
            .collect(Collectors.toCollection(HashSet::new));
    RoutePacking packing = ship.packing();
    boolean hasShipSizes = !packing.estimatedHold() && !ship.containerSizes().isEmpty();
    if (hasShipSizes) {
      allowed.retainAll(ship.containerSizes());
    }
    if (packing.gridSizes() != null) {
      allowed.retainAll(packing.gridSizes());
    }
    if (!packing.grids().isEmpty()) {
      allowed.removeIf(
          size -> packing.grids().stream().noneMatch(grid -> grid.sizes().contains(size)));
    }
    UUID from = stops.get(lot.buyStop()).terminalId();
    UUID to = stops.get(lot.sellStop()).terminalId();
    boolean source = constrain(from, lot.commodityId(), allowed);
    boolean destination = constrain(to, lot.commodityId(), allowed);
    boolean known =
        source
            && destination
            && (hasShipSizes || packing.gridSizes() != null || !packing.grids().isEmpty());
    int whole = WholeBoxes.upTo(scu, allowed);
    Map<Integer, Integer> load = assumed(from, ship, scu);
    Map<Integer, Integer> unload = assumed(to, ship, scu);
    TradeLoadingConcern concern = concern(allowed, whole, scu, known, load, unload);
    if (concern != null) {
      boolean partial = concern == TradeLoadingConcern.PARTIAL_BOX;
      TradeLoadingAdvice hint =
          new TradeLoadingAdvice(
              number, lot.commodityId(), concern, partial ? scu : null, partial ? whole : null);
      advice.get(lot.buyStop()).add(hint);
      advice.get(lot.sellStop()).add(hint);
    }
    return new Freight(lot, scu, allowed, load, unload);
  }

  private boolean constrain(
      @NotNull UUID terminal, @NotNull UUID commodity, @NotNull Set<Integer> allowed) {
    List<Integer> boxes = sizes.get(new Offer(terminal, commodity));
    if (boxes != null) {
      allowed.retainAll(boxes);
    }
    RouteTerminal place = terminals.get(terminal);
    if (place == null || place.maxContainerScu() == null) {
      return false;
    }
    allowed.removeIf(size -> size > place.maxContainerScu());
    return boxes != null;
  }

  @NotNull
  private Map<Integer, Integer> assumed(@NotNull UUID terminal, @NotNull RouteShip ship, int scu) {
    RouteTerminal place = terminals.get(terminal);
    return place == null ? Map.of() : LoadingTimes.assumedBoxes(place, ship, scu).boxes();
  }

  @Nullable
  private static TradeLoadingConcern concern(
      @NotNull Set<Integer> allowed,
      int whole,
      int scu,
      boolean known,
      @NotNull Map<Integer, Integer> load,
      @NotNull Map<Integer, Integer> unload) {
    if (allowed.isEmpty()) {
      return TradeLoadingConcern.BOXES_INCOMPATIBLE;
    }
    if (whole < scu) {
      return TradeLoadingConcern.PARTIAL_BOX;
    }
    if (!known) {
      return TradeLoadingConcern.BOXES_UNKNOWN;
    }
    return load.equals(unload) && allowed.containsAll(load.keySet())
        ? null
        : TradeLoadingConcern.BOX_TIME;
  }

  /** One ship's part of a lot with its potential sizes and assumed box mixes. */
  private record Freight(
      @NotNull RouteLot lot,
      int scu,
      @NotNull Set<Integer> sizes,
      @NotNull Map<Integer, Integer> load,
      @NotNull Map<Integer, Integer> unload) {
    boolean aboard(int stop) {
      return lot.buyStop() <= stop && stop < lot.sellStop();
    }
  }

  /** The clock groups a commodity even when its lots have different destinations. */
  private static void checkTransfers(
      @NotNull List<PlannedStop> stops,
      int ship,
      @NotNull List<Freight> freight,
      @NotNull List<Set<TradeLoadingAdvice>> advice) {
    if (freight.size() < 2) {
      return;
    }
    for (int stop = 0; stop < stops.size(); stop++) {
      List<ShipHandling> handling = stops.get(stop).ships();
      if (handling.isEmpty()) {
        continue;
      }
      ShipHandling actual = handling.get(ship);
      if (differs(actual.loading(), stop, freight, true)
          || differs(actual.unloading(), stop, freight, false)) {
        advice
            .get(stop)
            .add(new TradeLoadingAdvice(ship + 1, null, TradeLoadingConcern.BOX_TIME, null, null));
      }
    }
  }

  private static boolean differs(
      @Nullable LoadingJob job, int stop, @NotNull List<Freight> freight, boolean load) {
    if (job == null) {
      return false;
    }
    Map<Integer, Integer> boxes = new HashMap<>();
    for (Freight part : freight) {
      if ((load ? part.lot().buyStop() : part.lot().sellStop()) == stop) {
        (load ? part.load() : part.unload())
            .forEach((size, count) -> boxes.merge(size, count, Integer::sum));
      }
    }
    return !boxes.equals(job.boxes().boxes());
  }

  private static void checkGrids(
      @NotNull List<RoutePacking.Grid> grids,
      int number,
      @NotNull List<Freight> freight,
      @NotNull List<Set<TradeLoadingAdvice>> advice) {
    if (grids.isEmpty()) {
      return;
    }
    for (int stop = 0; stop < advice.size(); stop++) {
      int here = stop;
      List<Freight> aboard =
          freight.stream().filter(part -> part.aboard(here) && !part.sizes().isEmpty()).toList();
      if (aboard.stream().noneMatch(part -> part.lot().buyStop() == here)) {
        continue;
      }
      TradeLoadingConcern concern = gridConcern(grids, aboard);
      if (concern != null) {
        advice.get(stop).add(new TradeLoadingAdvice(number, null, concern, null, null));
      }
    }
  }

  @Nullable
  private static TradeLoadingConcern gridConcern(
      @NotNull List<RoutePacking.Grid> grids, @NotNull List<Freight> aboard) {
    Set<Set<Integer>> groups =
        aboard.stream().map(Freight::sizes).collect(Collectors.toCollection(HashSet::new));
    groups.add(aboard.stream().flatMap(part -> part.sizes().stream()).collect(Collectors.toSet()));
    for (Set<Integer> group : groups) {
      int required =
          aboard.stream()
              .filter(part -> group.containsAll(part.sizes()))
              .mapToInt(Freight::scu)
              .sum();
      if (required > WholeBoxes.space(grids, group)) {
        return TradeLoadingConcern.GRID_SPACE;
      }
    }
    Map<Integer, Integer> boxes = new HashMap<>();
    aboard.forEach(
        part -> part.load().forEach((size, count) -> boxes.merge(size, count, Integer::sum)));
    for (Map.Entry<Integer, Integer> entry : boxes.entrySet()) {
      int size = entry.getKey();
      if (entry.getValue() * size > WholeBoxes.space(grids, Set.of(size))) {
        return TradeLoadingConcern.BOX_TIME;
      }
    }
    return null;
  }
}
