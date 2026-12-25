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

import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.CommodityAdmission;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RatingAdmission;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteCommodity;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteOffer;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.TerminalAdmission;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.Underway;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo.CargoPlan;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Everything a request may trade: the terminals it may stop at and their admitted rows. Terminals
 * and commodities are numbered in the order of their ids, so equal data gives equal numbers.
 *
 * @param stops the terminals by number
 * @param commodities the commodities by number
 */
public record RouteMarket(
    @NotNull @Unmodifiable List<StopCandidate> stops,
    @NotNull @Unmodifiable List<RouteCommodity> commodities) {

  /** Copies the lists. */
  public RouteMarket {
    stops = List.copyOf(stops);
    commodities = List.copyOf(commodities);
  }

  /**
   * Applies the filters of a request. A commodity nobody buys or nobody sells is left out, and with
   * it a terminal that trades nothing else, unless the member named it.
   *
   * @param query the request
   * @param snapshot the data
   * @return the market
   */
  @NotNull
  public static RouteMarket of(@NotNull RouteQuery query, @NotNull RouteSnapshot snapshot) {
    List<RouteTerminal> terminals = admittedTerminals(query, snapshot);
    Set<UUID> aboard = aboard(query.underway());
    List<RouteOffer> rows = admittedRows(query, snapshot, terminals, aboard);
    List<RouteCommodity> commodities = tradableBothWays(rows, snapshot, aboard);
    Map<UUID, Integer> numbers = new HashMap<>();
    for (RouteCommodity commodity : commodities) {
      numbers.put(commodity.id(), numbers.size());
    }
    Map<UUID, Rows> byTerminal = new HashMap<>();
    for (RouteOffer row : rows) {
      Integer number = numbers.get(row.commodityId());
      if (number != null) {
        byTerminal.computeIfAbsent(row.terminalId(), _ -> new Rows()).add(number, row);
      }
    }
    Set<UUID> named = query.namedTerminalIds();
    Stream<StopCandidate> stops =
        terminals.stream()
            .filter(stop -> byTerminal.containsKey(stop.id()) || named.contains(stop.id()))
            .map(stop ->
                byTerminal
                    .getOrDefault(stop.id(), new Rows())
                    .candidate(stop, query.plannedRuns()));
    return new RouteMarket(
        Stream.concat(stops, Stream.ofNullable(query.underway()).map(RouteMarket::cargoAboard))
            .toList(),
        commodities);
  }

  @NotNull
  private static Set<UUID> aboard(@Nullable Underway underway) {
    return underway == null
        ? Set.of()
        : underway.cargo().stream()
            .map(Underway.Cargo::commodityId)
            .collect(Collectors.toUnmodifiableSet());
  }

  /** Stands in for the terminal a flight under way starts at. */
  @NotNull
  private static StopCandidate cargoAboard(@NotNull Underway underway) {
    return StopCandidate.of(
        new RouteTerminal(
            Underway.ABOARD,
            null,
            underway.placeId(),
            LocationKind.OTHER,
            Set.of(),
            null,
            false,
            null,
            null),
        Map.of(),
        Map.of(),
        1);
  }

  /** Whether a stop stands for the cargo aboard. */
  boolean isAboard(int stop) {
    return stops.get(stop).terminal().id().equals(Underway.ABOARD);
  }

  /**
   * Returns the number of a terminal.
   *
   * @param terminal a terminal of this market, as every named one is
   * @return its number
   */
  int numberOf(@NotNull UUID terminal) {
    return IntStream.range(0, stops.size())
        .filter(number -> stops.get(number).terminal().id().equals(terminal))
        .findFirst()
        .orElseThrow();
  }

  /**
   * Whether all of some terminals can be stops.
   *
   * @param terminals the terminals
   * @return {@code false} when the request does not let one of them in
   */
  boolean trades(@NotNull Collection<UUID> terminals) {
    return stops.stream()
        .map(stop -> stop.terminal().id())
        .collect(Collectors.toSet())
        .containsAll(terminals);
  }

  /**
   * Finds the stop order of some terminals.
   *
   * @param terminals terminals of this market in flying order
   * @return their order
   */
  @NotNull
  StopOrder orderOf(@NotNull List<UUID> terminals) {
    return new StopOrder(terminals.stream().mapToInt(this::numberOf).toArray());
  }

  /**
   * Returns the number of a commodity.
   *
   * @param commodity a commodity
   * @return its number, or nothing when the request does not let it be traded
   */
  @NotNull
  OptionalInt commodityNumber(@NotNull UUID commodity) {
    return IntStream.range(0, commodities.size())
        .filter(number -> commodities.get(number).id().equals(commodity))
        .findFirst();
  }

  /**
   * Turns cargo into the numbers of this market.
   *
   * @param lots the cargo
   * @param ships how many ships carry it
   * @return the cargo of each ship, without what the request does not let it trade
   */
  @NotNull
  List<CargoPlan> cargoOf(@NotNull List<WantedLot> lots, int ships) {
    return IntStream.range(0, ships)
        .mapToObj(ship ->
            new CargoPlan(
                lots.stream()
                    .filter(lot -> lot.scuPerShip().get(ship) > 0)
                    .flatMap(lot ->
                        commodityNumber(lot.commodityId()).stream()
                            .mapToObj(commodity -> lot.of(ship, commodity)))
                    .toList()))
        .toList();
  }

  /** Finds the terminals a route may stop at, in the order of their ids. */
  @NotNull
  private static List<RouteTerminal> admittedTerminals(
      @NotNull RouteQuery query, @NotNull RouteSnapshot snapshot) {
    TerminalAdmission admission = new TerminalAdmission(query, snapshot.ratings());
    return snapshot.terminals().values().stream()
        .filter(terminal -> admission.judge(terminal).isAdmitted())
        .sorted(Comparator.comparing(RouteTerminal::id))
        .toList();
  }

  /**
   * Finds the rows of the admitted terminals; one without a loading mode trades nothing. What is
   * aboard may be sold whatever the commodity filters.
   */
  @NotNull
  private static List<RouteOffer> admittedRows(
      @NotNull RouteQuery query,
      @NotNull RouteSnapshot snapshot,
      @NotNull List<RouteTerminal> terminals,
      @NotNull Set<UUID> aboard) {
    Set<UUID> trading =
        terminals.stream()
            .filter(stop -> !stop.loadingModes().isEmpty())
            .map(RouteTerminal::id)
            .collect(Collectors.toSet());
    CommodityAdmission admission = new CommodityAdmission(query.commodities());
    RatingAdmission thresholds = new RatingAdmission(query.offers());
    Set<UUID> commodities =
        snapshot.commodities().values().stream()
            .filter(commodity -> admission.judge(commodity).isAdmitted())
            .map(RouteCommodity::id)
            .collect(Collectors.toSet());
    return snapshot.offers().stream()
        .filter(row ->
            commodities.contains(row.commodityId())
                || (row.side() == TradeSide.SALE && aboard.contains(row.commodityId())))
        .filter(row -> trading.contains(row.terminalId()))
        .filter(row -> row.likely() || !query.offers().probablyAvailableOnly())
        .filter(row -> thresholds.admitsAvailability(snapshot.ratings().availabilityOf(row)))
        .filter(row -> StopCandidate.perRun(row, query.plannedRuns()) > 0)
        .toList();
  }

  @NotNull
  private static List<RouteCommodity> tradableBothWays(
      @NotNull Collection<RouteOffer> rows,
      @NotNull RouteSnapshot snapshot,
      @NotNull Set<UUID> aboard) {
    Set<UUID> bought = new HashSet<>(aboard);
    Set<UUID> sold = new HashSet<>();
    for (RouteOffer row : rows) {
      (row.side() == TradeSide.PURCHASE ? bought : sold).add(row.commodityId());
    }
    bought.retainAll(sold);
    List<RouteCommodity> commodities = new ArrayList<>();
    for (UUID id : bought) {
      commodities.add(snapshot.commodities().get(id));
    }
    commodities.sort(Comparator.comparing(RouteCommodity::id));
    return commodities;
  }

  /** The rows of one terminal by the commodity's number. */
  private static final class Rows {

    private final Map<Integer, RouteOffer> purchases = new HashMap<>();
    private final Map<Integer, RouteOffer> sales = new HashMap<>();

    private void add(int commodity, @NotNull RouteOffer row) {
      (row.side() == TradeSide.PURCHASE ? purchases : sales).put(commodity, row);
    }

    @NotNull
    private StopCandidate candidate(@NotNull RouteTerminal terminal, int runs) {
      return StopCandidate.of(terminal, purchases, sales, runs);
    }
  }
}
