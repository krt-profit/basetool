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

import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.Admission;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.CommodityAdmission;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteCommodity;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteOffer;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.TerminalAdmission;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.TradeSide;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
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
    List<Admitted> terminals = admittedTerminals(query, snapshot);
    List<RouteOffer> rows = admittedRows(query, snapshot, terminals);
    List<RouteCommodity> commodities = tradableBothWays(rows, snapshot);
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
    List<StopCandidate> stops =
        terminals.stream()
            .filter(stop -> byTerminal.containsKey(stop.id()) || named.contains(stop.id()))
            .map(stop ->
                byTerminal
                    .getOrDefault(stop.id(), new Rows())
                    .candidate(stop.terminal(), stop.marked(), query.plannedRuns()))
            .toList();
    return new RouteMarket(stops, commodities);
  }

  /** Finds the terminals a route may stop at, in the order of their ids. */
  @NotNull
  private static List<Admitted> admittedTerminals(
      @NotNull RouteQuery query, @NotNull RouteSnapshot snapshot) {
    TerminalAdmission admission = new TerminalAdmission(query);
    List<Admitted> admitted = new ArrayList<>();
    for (RouteTerminal terminal : snapshot.terminals().values()) {
      Admission verdict = admission.judge(terminal);
      if (verdict.isAdmitted()) {
        admitted.add(new Admitted(terminal, verdict == Admission.ADMITTED_MARKED));
      }
    }
    admitted.sort(Comparator.comparing(Admitted::id));
    return admitted;
  }

  /** Finds the rows of the admitted terminals; one without a loading mode trades nothing. */
  @NotNull
  private static List<RouteOffer> admittedRows(
      @NotNull RouteQuery query,
      @NotNull RouteSnapshot snapshot,
      @NotNull List<Admitted> terminals) {
    Set<UUID> trading =
        terminals.stream()
            .filter(stop -> !stop.terminal().loadingModes().isEmpty())
            .map(Admitted::id)
            .collect(Collectors.toSet());
    CommodityAdmission admission = new CommodityAdmission(query.commodities());
    Set<UUID> commodities =
        snapshot.commodities().values().stream()
            .filter(commodity -> admission.judge(commodity).isAdmitted())
            .map(RouteCommodity::id)
            .collect(Collectors.toSet());
    return snapshot.offers().stream()
        .filter(row -> commodities.contains(row.commodityId()))
        .filter(row -> trading.contains(row.terminalId()))
        .filter(row -> row.likely() || !query.offers().probablyAvailableOnly())
        .filter(row -> StopCandidate.perRun(row, query.plannedRuns()) > 0)
        .toList();
  }

  @NotNull
  private static List<RouteCommodity> tradableBothWays(
      @NotNull Collection<RouteOffer> rows, @NotNull RouteSnapshot snapshot) {
    Set<UUID> bought = new HashSet<>();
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

  /** A terminal a route may stop at, marked when only its name in the request lets it in. */
  private record Admitted(@NotNull RouteTerminal terminal, boolean marked) {

    @NotNull
    private UUID id() {
      return terminal.id();
    }
  }

  /** The rows of one terminal by the commodity's number. */
  private static final class Rows {

    private final Map<Integer, RouteOffer> purchases = new HashMap<>();
    private final Map<Integer, RouteOffer> sales = new HashMap<>();

    private void add(int commodity, @NotNull RouteOffer row) {
      (row.side() == TradeSide.PURCHASE ? purchases : sales).put(commodity, row);
    }

    @NotNull
    private StopCandidate candidate(@NotNull RouteTerminal terminal, boolean marked, int runs) {
      return StopCandidate.of(terminal, marked, purchases, sales, runs);
    }
  }
}
