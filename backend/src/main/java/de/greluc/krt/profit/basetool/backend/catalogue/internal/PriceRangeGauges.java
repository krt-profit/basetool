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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.springframework.boot.context.event.ApplicationStartedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Publishes how many priced sides have which kind of UEX price range (REQ-TRADE-179). */
@Component
class PriceRangeGauges {

  private static final List<String> SIDES = List.of("buy", "sell");
  private static final List<String> STATES = List.of("moved", "flat", "none", "outdated");

  private final MaterialPriceRepository prices;
  private final ExternalSyncRunRepository runs;
  private volatile Map<Series, Long> counted = Map.of();

  /**
   * Registers a gauge per side and state, each at 0 until the first count.
   *
   * @param prices counts the price sides
   * @param runs knows the live game version of the last range run
   * @param registry the registry of the gauges
   */
  PriceRangeGauges(
      @NotNull MaterialPriceRepository prices,
      @NotNull ExternalSyncRunRepository runs,
      @NotNull MeterRegistry registry) {
    this.prices = prices;
    this.runs = runs;
    for (String side : SIDES) {
      for (String state : STATES) {
        Series series = new Series(side, state);
        Gauge.builder(CatalogueMetricNames.PRICE_RANGES, this, gauges -> gauges.sidesOf(series))
            .tag(CatalogueMetricNames.TAG_SIDE, side)
            .tag(CatalogueMetricNames.TAG_STATE, state)
            .strongReference(true)
            .register(registry);
      }
    }
  }

  /** Counts the stored ranges at the start and after a run; before the first run nothing counts. */
  @EventListener(ApplicationStartedEvent.class)
  public void refresh() {
    runs.findFirstBySourceSystemAndAggregateAndGameVersionIsNotNullOrderByStartedAtDesc(
            SyncSourceSystem.UEX, SyncAggregate.COMMODITY_PRICE_RANGE)
        .map(ExternalSyncRun::getGameVersion)
        .map(prices::countRangeStates)
        .ifPresent(this::publish);
  }

  private long sidesOf(@NotNull Series series) {
    return counted.getOrDefault(series, 0L);
  }

  private void publish(@NotNull List<PriceRangeCount> counts) {
    counted =
        counts.stream()
            .collect(
                Collectors.toUnmodifiableMap(
                    count -> new Series(count.getSide(), count.getState()),
                    PriceRangeCount::getSides));
  }

  /**
   * The labels of one gauge.
   *
   * @param side the side of the price
   * @param state the state of its range
   */
  private record Series(String side, String state) {}
}
