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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTradeSide;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MemberTradePrice;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MemberTradePrices;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Keeps the lowest and highest price members met per price row, side and day (REQ-TRADE-199). */
@Service
@RequiredArgsConstructor
class StoredMemberTradePrices implements MemberTradePrices {

  /** How far a price may lie from the last known one, as a share of that one. */
  private static final BigDecimal TOLERANCE = new BigDecimal("0.25");

  private final TradePriceReportRepository reports;
  private final MemberPriceMetrics metrics;
  private final Clock clock;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void add(@NotNull UUID terminalId, @NotNull List<MemberTradePrice> prices) {
    if (prices.isEmpty()) {
      return;
    }
    Map<UUID, LastPriceRow> lastPrices = lastPrices(terminalId, prices);
    NavigableMap<PriceSide, Span> spans = new TreeMap<>(PriceSide.LOCK_ORDER);
    int taken = 0;
    for (MemberTradePrice price : prices) {
      LastPriceRow row = lastPrices.get(price.commodityId());
      if (row != null && isNear(price.price(), lastPrice(row, price.side()))) {
        spans.merge(
            new PriceSide(row.getPriceId(), price.side()), Span.of(price.price()), Span::join);
        taken++;
      }
    }
    LocalDate today = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
    spans.forEach((side, span) ->
        reports.widenMemberDay(
            side.priceId(), side.side().name(), today, span.lowest(), span.highest()));
    metrics.countCommitted(taken, prices.size() - taken);
  }

  @NotNull
  private Map<UUID, LastPriceRow> lastPrices(
      @NotNull UUID terminalId, @NotNull List<MemberTradePrice> prices) {
    return reports
        .findLastPrices(
            terminalId,
            prices.stream().map(MemberTradePrice::commodityId).collect(Collectors.toSet()))
        .stream()
        .collect(Collectors.toMap(LastPriceRow::getCommodityId, Function.identity()));
  }

  @Nullable
  private static BigDecimal lastPrice(@NotNull LastPriceRow row, @NotNull MapTradeSide side) {
    return switch (side) {
      case BUY -> row.getPriceBuy();
      case SELL -> row.getPriceSell();
    };
  }

  private static boolean isNear(@NotNull BigDecimal price, @Nullable BigDecimal last) {
    return last != null
        && last.signum() > 0
        && price.subtract(last).abs().compareTo(last.multiply(TOLERANCE)) <= 0;
  }

  /**
   * One side of a price row.
   *
   * @param priceId the price row
   * @param side the side
   */
  private record PriceSide(@NotNull UUID priceId, @NotNull MapTradeSide side) {

    /**
     * One order for every writer, PostgreSQL's order of the ids, so that none waits in a circle.
     */
    private static final Comparator<PriceSide> LOCK_ORDER =
        Comparator.comparing((PriceSide key) -> key.priceId().toString())
            .thenComparing(PriceSide::side);
  }

  /**
   * From the lowest to the highest price.
   *
   * @param lowest the lowest price
   * @param highest the highest price
   */
  private record Span(@NotNull BigDecimal lowest, @NotNull BigDecimal highest) {

    @NotNull
    private static Span of(@NotNull BigDecimal price) {
      return new Span(price, price);
    }

    @NotNull
    private Span join(@NotNull Span other) {
      return new Span(lowest.min(other.lowest), highest.max(other.highest));
    }
  }
}
