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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search;

import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteObjective;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteOffer;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteShip;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

/**
 * The best route in whole 32 SCU boxes, found by trying every stop order with every cargo and by
 * plain arithmetic beside the engine. Smaller boxes can only make a route better.
 *
 * <p>Two rules of the cargo plan bind it as well: a convoy whose time counts divides its cargo by
 * capacity (REQ-TRADE-038), so its ships must be equal and carry the same here, and the fastest
 * route has the hold filled for profit (REQ-TRADE-034).
 */
final class WholeBoxReference {

  static final int BOX = 32;

  private static final int OVERHEAD = 300;
  private static final int SURCHARGE = 60;
  private static final int ELEVATOR = 20;
  private static final int DOCK = 300;
  private static final int AUTO_BASE = 120;

  /** The boxes there are, the largest first, and the seconds an auto-loader takes for each. */
  private static final int[] BOX_SIZES = {32, 24, 16, 8, 4, 2, 1};

  private static final int[] AUTO_SECONDS = {18, 15, 12, 8, 5, 3, 2};

  private final RouteInstances.Market market;
  private final RouteQuery query;
  private final boolean dividesEqually;
  private double best = Double.NEGATIVE_INFINITY;

  /** The profit and the value of the order being tried. */
  private long orderProfit;

  private double orderValue;

  private WholeBoxReference(RouteInstances.Market market, RouteQuery query) {
    this.market = market;
    this.query = query;
    this.dividesEqually =
        query.ships().size() > 1
            && (query.objective() != RouteObjective.MAX_PROFIT || query.timeLimit() != null);
    if (dividesEqually && Set.copyOf(query.ships()).size() > 1) {
      throw new IllegalArgumentException("A convoy whose time counts needs equal ships here");
    }
  }

  /** What is bought at one landing and sold at a later one, in hundredths of an aUEC per box. */
  private record Deal(
      int from, int to, long purchase, long sale, RouteOffer source, RouteOffer sink) {}

  /** What every ship unloads and loads at every landing, by landing, ship and commodity. */
  private record Handling(int[][][] unloaded, int[][][] loaded) {}

  /** Returns the best profit, profit per hour or negative duration, minus infinity without any. */
  static double best(RouteInstances.Market market, RouteQuery query) {
    WholeBoxReference reference = new WholeBoxReference(market, query);
    reference.extend(new ArrayList<>());
    return reference.best;
  }

  /** Rates a route the engine found, from its stops and trades alone. */
  static double rate(RouteInstances.Market market, RouteQuery query, RoutePlan plan) {
    int ships = query.ships().size();
    int[][][] unloaded = new int[plan.stops().size()][ships][];
    int[][][] loaded = new int[plan.stops().size()][ships][];
    long profit = 0;
    for (int landing = 0; landing < plan.stops().size(); landing++) {
      List<TradeLine> trades = plan.stops().get(landing).trades();
      for (int ship = 0; ship < ships; ship++) {
        unloaded[landing][ship] = amounts(trades, TradeSide.SALE, ship);
        loaded[landing][ship] = amounts(trades, TradeSide.PURCHASE, ship);
      }
      for (TradeLine line : trades) {
        long value = line.scu() * line.offer().cautiousPrice();
        profit += line.offer().side() == TradeSide.SALE ? value : -value;
      }
    }
    WholeBoxReference reference = new WholeBoxReference(market, query);
    List<UUID> landings = plan.stops().stream().map(PlannedStop::terminalId).toList();
    return reference.value(profit, reference.seconds(landings, new Handling(unloaded, loaded)));
  }

  private static int[] amounts(List<TradeLine> trades, TradeSide side, int ship) {
    return trades.stream()
        .filter(line -> line.offer().side() == side)
        .mapToInt(line -> line.scuPerShip().get(ship))
        .toArray();
  }

  /** Tries every order that starts with these stops. */
  private void extend(List<UUID> order) {
    UUID end = query.endTerminalId();
    if (order.size() >= 2
        && (end == null || order.getLast().equals(end))
        && order.containsAll(query.forcedTerminalIds())) {
      tryCargo(order);
    }
    if (order.size() == query.maxStops()) {
      return;
    }
    UUID start = query.startTerminalId();
    for (UUID next : market.terminalIds()) {
      if (!order.contains(next) && (!order.isEmpty() || start == null || next.equals(start))) {
        order.add(next);
        extend(order);
        order.removeLast();
      }
    }
  }

  private void tryCargo(List<UUID> order) {
    List<UUID> landings = new ArrayList<>(order);
    if (query.roundTrip()) {
      landings.add(order.getFirst());
    }
    List<Deal> deals = deals(landings);
    List<List<int[]>> cargos =
        query.ships().stream().map(ship -> cargos(ship, deals, landings.size())).toList();
    orderProfit = 0;
    orderValue = Double.NEGATIVE_INFINITY;
    tryConvoy(landings, deals, cargos, new ArrayList<>());
    best = Math.max(best, orderValue);
  }

  private List<Deal> deals(List<UUID> landings) {
    List<Deal> deals = new ArrayList<>();
    for (int from = 0; from < landings.size(); from++) {
      for (int to = from + 1; to < landings.size(); to++) {
        for (RouteOffer source : offers(landings.get(from), TradeSide.PURCHASE)) {
          for (RouteOffer sink : offers(landings.get(to), TradeSide.SALE)) {
            if (source.commodityId().equals(sink.commodityId())
                && sink.cautiousPrice() > source.cautiousPrice()) {
              deals.add(
                  new Deal(
                      from,
                      to,
                      source.cautiousPrice() * BOX,
                      sink.cautiousPrice() * BOX,
                      source,
                      sink));
            }
          }
        }
      }
    }
    return deals;
  }

  private List<RouteOffer> offers(UUID terminal, TradeSide side) {
    return market.snapshot().offers().stream()
        .filter(offer -> offer.terminalId().equals(terminal) && offer.side() == side)
        .toList();
  }

  /** Lists the boxes by deal of every cargo a ship can carry and pay for. */
  private List<int[]> cargos(RouteShip ship, List<Deal> deals, int landings) {
    List<int[]> cargos = new ArrayList<>();
    addCargos(ship, deals, landings, new int[deals.size()], 0, cargos);
    return cargos;
  }

  private void addCargos(
      RouteShip ship, List<Deal> deals, int landings, int[] boxes, int next, List<int[]> cargos) {
    if (next == deals.size()) {
      if (pays(ship, deals, boxes, landings)) {
        cargos.add(boxes.clone());
      }
      return;
    }
    while (fits(ship, deals, boxes, deals.get(next))) {
      addCargos(ship, deals, landings, boxes, next + 1, cargos);
      boxes[next]++;
    }
    boxes[next] = 0;
  }

  private boolean fits(RouteShip ship, List<Deal> deals, int[] boxes, Deal added) {
    for (int leg = added.from; leg < added.to; leg++) {
      int aboard = 0;
      for (int i = 0; i < boxes.length; i++) {
        aboard += deals.get(i).from <= leg && leg < deals.get(i).to ? boxes[i] : 0;
      }
      if (aboard * BOX > ship.plannedScu()) {
        return false;
      }
    }
    return isInStock(deals, List.of(boxes));
  }

  private static boolean pays(RouteShip ship, List<Deal> deals, int[] boxes, int landings) {
    if (ship.startingCapital() == null) {
      return true;
    }
    long cash = ship.startingCapital() * 100;
    for (int landing = 0; landing < landings; landing++) {
      for (int i = 0; i < boxes.length; i++) {
        cash += deals.get(i).to == landing ? boxes[i] * deals.get(i).sale : 0;
        cash -= deals.get(i).from == landing ? boxes[i] * deals.get(i).purchase : 0;
      }
      if (cash < 0) {
        return false;
      }
    }
    return true;
  }

  private void tryConvoy(
      List<UUID> landings, List<Deal> deals, List<List<int[]>> cargos, List<int[]> chosen) {
    if (chosen.size() == cargos.size()) {
      Handling handling = handling(landings.size(), deals, chosen);
      if (isTraded(landings, handling)) {
        weigh(profit(deals, chosen), seconds(landings, handling));
      }
      return;
    }
    List<int[]> choices =
        dividesEqually && !chosen.isEmpty()
            ? List.of(chosen.getFirst())
            : cargos.get(chosen.size());
    for (int[] cargo : choices) {
      chosen.add(cargo);
      if (isInStock(deals, chosen)) {
        tryConvoy(landings, deals, cargos, chosen);
      }
      chosen.removeLast();
    }
  }

  /** Takes a cargo that makes the order better, under fastest only one that earns no less. */
  private void weigh(long profit, double seconds) {
    double value = value(profit, seconds);
    boolean fullest = query.objective() != RouteObjective.FASTEST || profit == orderProfit;
    if (fullest ? value > orderValue : profit > orderProfit) {
      orderProfit = profit;
      orderValue = value;
    }
  }

  private boolean isInStock(List<Deal> deals, List<int[]> chosen) {
    for (Deal deal : deals) {
      for (RouteOffer offer : List.of(deal.source, deal.sink)) {
        int boxes =
            IntStream.range(0, deals.size())
                .filter(i -> deals.get(i).source == offer || deals.get(i).sink == offer)
                .map(i -> chosen.stream().mapToInt(cargo -> cargo[i]).sum())
                .sum();
        if (offer.scu() != null && boxes * BOX > offer.scu() / query.plannedRuns()) {
          return false;
        }
      }
    }
    return true;
  }

  private static long profit(List<Deal> deals, List<int[]> chosen) {
    long profit = 0;
    for (int[] cargo : chosen) {
      for (int i = 0; i < cargo.length; i++) {
        profit += cargo[i] * (deals.get(i).sale - deals.get(i).purchase);
      }
    }
    return profit;
  }

  private static Handling handling(int landings, List<Deal> deals, List<int[]> chosen) {
    int[][][] unloaded = new int[landings][chosen.size()][deals.size()];
    int[][][] loaded = new int[landings][chosen.size()][deals.size()];
    for (int ship = 0; ship < chosen.size(); ship++) {
      for (int i = 0; i < deals.size(); i++) {
        unloaded[deals.get(i).to][ship][i] = chosen.get(ship)[i] * BOX;
        loaded[deals.get(i).from][ship][i] = chosen.get(ship)[i] * BOX;
      }
    }
    return new Handling(unloaded, loaded);
  }

  /** Whether something is traded at every stop the member did not name. */
  private boolean isTraded(List<UUID> landings, Handling handling) {
    Set<UUID> named = query.namedTerminalIds();
    return landings.stream()
        .allMatch(stop ->
            named.contains(stop)
                || IntStream.range(0, landings.size())
                    .filter(landing -> landings.get(landing).equals(stop))
                    .anyMatch(landing -> busyShips(handling, landing) > 0));
  }

  private static int busyShips(Handling handling, int landing) {
    return (int)
        IntStream.range(0, handling.loaded[landing].length)
            .filter(ship ->
                Arrays.stream(handling.loaded[landing][ship]).sum()
                        + Arrays.stream(handling.unloaded[landing][ship]).sum()
                    > 0)
            .count();
  }

  /** Adds up flights, overheads, loading and what further ships add. */
  private double seconds(List<UUID> landings, Handling handling) {
    double seconds = 0;
    int visitors = 0;
    for (int landing = 0; landing < landings.size(); landing++) {
      UUID here = landings.get(landing);
      boolean sameVisit = false;
      boolean isReturn = false;
      if (landing > 0) {
        UUID before = landings.get(landing - 1);
        seconds += market.legs().seconds(before, here);
        sameVisit = terminal(before).placeId().equals(terminal(here).placeId());
        isReturn = here.equals(landings.getFirst());
      }
      seconds += sameVisit || isReturn ? 0 : OVERHEAD;
      int busy = busyShips(handling, landing);
      int charged = sameVisit ? Math.max(1, visitors) : 1;
      seconds += SURCHARGE * Math.max(0, busy - charged);
      visitors = sameVisit ? Math.max(visitors, busy) : busy;
      double longest = 0;
      for (int ship = 0; ship < handling.loaded[landing].length; ship++) {
        double own = job(here, handling.unloaded[landing][ship]);
        longest = Math.max(longest, own + job(here, handling.loaded[landing][ship]));
      }
      seconds += longest;
    }
    return seconds;
  }

  private RouteTerminal terminal(UUID id) {
    return market.snapshot().terminals().get(id);
  }

  /** Times one job of one ship; every commodity has boxes of its own. */
  private double job(UUID terminal, int[] amounts) {
    if (Arrays.stream(amounts).sum() == 0) {
      return 0;
    }
    Set<LoadingMode> modes = terminal(terminal).loadingModes();
    if (modes.contains(LoadingMode.LOADING_DOCK)) {
      return DOCK;
    }
    boolean elevator = modes.contains(LoadingMode.FREIGHT_ELEVATOR);
    int seconds = elevator ? 0 : AUTO_BASE;
    for (int amount : amounts) {
      int left = amount;
      for (int size = 0; size < BOX_SIZES.length; size++) {
        seconds += left / BOX_SIZES[size] * (elevator ? ELEVATOR : AUTO_SECONDS[size]);
        left %= BOX_SIZES[size];
      }
    }
    return seconds;
  }

  private double value(long profit, double seconds) {
    long minimum = query.minimumProfit() == null ? 1 : query.minimumProfit() * 100;
    if (profit < minimum
        || (query.timeLimit() != null && seconds > query.timeLimit().toSeconds())) {
      return Double.NEGATIVE_INFINITY;
    }
    return switch (query.objective()) {
      case MAX_PROFIT -> profit;
      case PROFIT_PER_HOUR -> profit * 3600.0 / seconds;
      case FASTEST -> -seconds;
    };
  }
}
