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

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceRange;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceRanges;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LatestPatchChange;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoutePriceRange;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteTrade;
import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Tells at each trade of an answer between which prices it moved (REQ-TRADE-199). */
@Component
@RequiredArgsConstructor
public class AnswerPriceRanges {

  private final TradePriceRanges ranges;
  private final LatestPatchChange patches;
  private final Clock clock;

  /**
   * Adds today's price range to every trade of an answer.
   *
   * @param answer the answer
   * @param walk how to reach its stops
   * @param <T> the kind of answer
   * @return the answer; a trade whose price row is gone has none
   */
  @NotNull
  public <T> T in(@NotNull T answer, @NotNull AnswerWalk<T> walk) {
    Set<UUID> terminals = new HashSet<>();
    T unchanged =
        walk.over(
            answer,
            stop -> {
              if (!stop.trades().isEmpty()) {
                terminals.add(stop.terminalId());
              }
              return stop;
            });
    if (terminals.isEmpty()) {
      return unchanged;
    }
    Map<Traded, TradePriceRange> found =
        ranges.at(terminals, patches.liveSince(clock.instant()).orElse(null)).stream()
            .collect(
                Collectors.toMap(
                    range -> new Traded(range.terminalId(), range.commodityId()),
                    Function.identity()));
    return walk.over(answer, stop -> stop.withTrades(told(stop, found)));
  }

  @NotNull
  private static List<TradeRouteTrade> told(
      @NotNull TradeRouteStop stop, @NotNull Map<Traded, TradePriceRange> found) {
    return stop.trades().stream()
        .map(trade ->
            trade.withPriceRange(
                rangeOf(found.get(new Traded(stop.terminalId(), trade.commodityId())), trade)))
        .toList();
  }

  @Nullable
  private static TradeRoutePriceRange rangeOf(
      @Nullable TradePriceRange range, @NotNull TradeRouteTrade trade) {
    if (range == null) {
      return null;
    }
    TradePriceRange.Side side =
        switch (trade.side()) {
          case PURCHASE -> range.buy();
          case SALE -> range.sell();
        };
    return new TradeRoutePriceRange(side.state(), side.low(), side.high(), range.beforePatch());
  }

  /** A commodity at a terminal. */
  private record Traded(@NotNull UUID terminalId, @NotNull UUID commodityId) {}
}
