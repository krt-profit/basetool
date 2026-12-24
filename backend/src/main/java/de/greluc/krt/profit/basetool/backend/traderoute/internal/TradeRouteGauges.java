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

import de.greluc.krt.profit.basetool.backend.catalogue.api.PriceRowAges;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceAge;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceLimits;
import de.greluc.krt.profit.basetool.backend.platform.api.BusinessGaugeSource;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.metrics.TradeRouteMetricNames;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.MultiGauge;
import io.micrometer.core.instrument.Tags;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Samples the tool's switch, the age of this replica's route data and the age bands of the price
 * rows (REQ-TRADE-179). The data's age has a series only while the tool is on and data is kept; it
 * is computed at each scrape from memory, so it grows while no sample succeeds.
 */
@Component
@RequiredArgsConstructor
class TradeRouteGauges implements BusinessGaugeSource {

  private final TradeRouteSwitch tool;
  private final RouteDataKeeper data;
  private final TradeCatalogueReader catalogue;
  private final TradePriceLimits priceLimits;
  private final Clock clock;

  private final AtomicLong enabled = new AtomicLong();
  private final Map<TradePriceAge, AtomicLong> priceRows = new EnumMap<>(TradePriceAge.class);
  private @Nullable MultiGauge snapshotAge;

  @Override
  public void register(@NotNull MeterRegistry registry) {
    Gauge.builder(TradeRouteMetricNames.ENABLED, enabled, AtomicLong::doubleValue)
        .description("1 while the route tool is switched on (REQ-TRADE-179)")
        .register(registry);
    for (TradePriceAge age : TradePriceAge.values()) {
      AtomicLong rows = new AtomicLong();
      priceRows.put(age, rows);
      Gauge.builder(TradeRouteMetricNames.PRICE_ROWS, rows, AtomicLong::doubleValue)
          .description("UEX price rows by age band (REQ-TRADE-179)")
          .tag(TradeRouteMetricNames.TAG_FRESHNESS, age.name().toLowerCase(Locale.ROOT))
          .register(registry);
    }
    snapshotAge =
        MultiGauge.builder(TradeRouteMetricNames.SNAPSHOT_AGE)
            .description("Age of the route data this replica computes on (REQ-TRADE-179)")
            .baseUnit(MetricNames.UNIT_SECONDS)
            .register(registry);
  }

  @Override
  public void sample() {
    Instant now = clock.instant();
    boolean on = tool.isEnabled();
    enabled.set(on ? 1 : 0);
    showSnapshotAge(on && data.readAt().isPresent());
    PriceRowAges rows =
        catalogue.priceRowAges(
            now.minus(Duration.ofDays(priceLimits.freshDays())),
            now.minus(Duration.ofDays(priceLimits.expireDays())));
    showPriceRows(TradePriceAge.FRESH, rows.fresh());
    showPriceRows(TradePriceAge.STALE, rows.stale());
    showPriceRows(TradePriceAge.EXPIRED, rows.expired());
  }

  private void showSnapshotAge(boolean shown) {
    Objects.requireNonNull(snapshotAge)
        .register(
            shown
                ? List.of(MultiGauge.Row.of(Tags.empty(), this, TradeRouteGauges::snapshotAge))
                : List.of(),
            true);
  }

  /** The seconds since the last good read, or not a number once the data is dropped. */
  private double snapshotAge() {
    return data.readAt()
        .map(readAt -> (double) Duration.between(readAt, clock.instant()).toSeconds())
        .orElse(Double.NaN);
  }

  private void showPriceRows(@NotNull TradePriceAge age, long rows) {
    Objects.requireNonNull(priceRows.get(age)).set(rows);
  }
}
