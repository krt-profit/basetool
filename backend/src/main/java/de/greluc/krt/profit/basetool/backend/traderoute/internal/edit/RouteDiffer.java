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

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeCatalogueLabels;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteChangeLine;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteNames;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.PlannedTrade;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Compares the cargo of a route with what was planned before (REQ-TRADE-051, REQ-TRADE-057). */
@Component
@RequiredArgsConstructor
class RouteDiffer {

  private final TradeCatalogueLabels labels;

  /**
   * Lists what became of every trade.
   *
   * @param before the cargo before
   * @param after the cargo now
   * @param kept whether it is the cargo before, cut to what still works
   * @param offered whether a trade of before could still take place on the route
   * @return the trades of before in their order, then the new ones
   */
  @NotNull
  List<TradeRouteChangeLine> compare(
      @NotNull List<PlannedTrade> before,
      @NotNull List<PlannedTrade> after,
      boolean kept,
      @NotNull Predicate<PlannedTrade> offered) {
    RouteNames names = namesOf(before, after);
    return Stream.concat(
            before.stream()
                .map(trade -> {
                  List<Integer> now =
                      after.stream()
                          .filter(trade::isLike)
                          .findFirst()
                          .map(PlannedTrade::scuPerShip)
                          .orElseGet(() -> nothing(trade));
                  return line(
                      statusOf(trade, now, kept, offered), trade, trade.scuPerShip(), now, names);
                }),
            after.stream()
                .filter(trade -> before.stream().noneMatch(trade::isLike))
                .map(trade ->
                    line(
                        TradeRouteChangeLine.Status.NEW,
                        trade,
                        nothing(trade),
                        trade.scuPerShip(),
                        names)))
        .toList();
  }

  @NotNull
  private static TradeRouteChangeLine.Status statusOf(
      @NotNull PlannedTrade trade,
      @NotNull List<Integer> now,
      boolean kept,
      @NotNull Predicate<PlannedTrade> offered) {
    if (now.equals(trade.scuPerShip())) {
      return kept ? TradeRouteChangeLine.Status.KEPT : TradeRouteChangeLine.Status.UNCHANGED;
    }
    if (total(now) == 0 && !offered.test(trade)) {
      return TradeRouteChangeLine.Status.NOT_SELLABLE_AS_PLANNED;
    }
    if (kept) {
      return TradeRouteChangeLine.Status.REDUCED;
    }
    return total(now) == 0
        ? TradeRouteChangeLine.Status.DROPPED
        : TradeRouteChangeLine.Status.CHANGED;
  }

  @NotNull
  private static TradeRouteChangeLine line(
      @NotNull TradeRouteChangeLine.Status status,
      @NotNull PlannedTrade trade,
      @NotNull List<Integer> before,
      @NotNull List<Integer> after,
      @NotNull RouteNames names) {
    return new TradeRouteChangeLine(
        status,
        trade.commodityId(),
        names.commodity(trade.commodityId()),
        trade.buyTerminalId(),
        names.terminal(trade.buyTerminalId()).name(),
        trade.sellTerminalId(),
        names.terminal(trade.sellTerminalId()).name(),
        total(before),
        total(after),
        before,
        after);
  }

  @NotNull
  private RouteNames namesOf(
      @NotNull List<PlannedTrade> before, @NotNull List<PlannedTrade> after) {
    Set<UUID> terminals = new HashSet<>();
    Set<UUID> commodities = new HashSet<>();
    Stream.concat(before.stream(), after.stream())
        .forEach(trade -> {
          terminals.add(trade.buyTerminalId());
          terminals.add(trade.sellTerminalId());
          commodities.add(trade.commodityId());
        });
    return new RouteNames(
        labels.terminalLabels(terminals), labels.commodityNames(commodities), Map.of());
  }

  @NotNull
  private static List<Integer> nothing(@NotNull PlannedTrade trade) {
    return Collections.nCopies(trade.scuPerShip().size(), 0);
  }

  private static int total(@NotNull List<Integer> scuPerShip) {
    return scuPerShip.stream().mapToInt(Integer::intValue).sum();
  }
}
