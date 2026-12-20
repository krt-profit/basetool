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

package de.greluc.krt.profit.basetool.backend.exchange.internal.catalog;

import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeMetricNames;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * The snapshot build's meters (REQ-CATX-012): the builds per domain and outcome, the current
 * version per domain and variant, and the largest current page per domain.
 */
@Component
public class ExchangeCatalogMetrics {

  private final MeterRegistry meterRegistry;

  /** The current version per domain and variant, 0 before the first build. */
  private final Map<ExchangeCatalogDomain, Map<ExchangeCatalogVariant, AtomicLong>> versions =
      new EnumMap<>(ExchangeCatalogDomain.class);

  /** The largest current page per domain, in bytes. */
  private final Map<ExchangeCatalogDomain, AtomicLong> maxPageBytes =
      new EnumMap<>(ExchangeCatalogDomain.class);

  /**
   * Registers the gauges of every domain and variant.
   *
   * @param meterRegistry the registry
   */
  public ExchangeCatalogMetrics(@NotNull MeterRegistry meterRegistry) {
    this.meterRegistry = meterRegistry;
    for (ExchangeCatalogDomain domain : ExchangeCatalogDomain.values()) {
      Map<ExchangeCatalogVariant, AtomicLong> perVariant =
          new EnumMap<>(ExchangeCatalogVariant.class);
      for (ExchangeCatalogVariant variant : ExchangeCatalogVariant.values()) {
        AtomicLong holder = new AtomicLong();
        Gauge.builder(
                ExchangeMetricNames.EXCHANGE_CATALOG_SNAPSHOT_VERSION,
                holder,
                AtomicLong::doubleValue)
            .tag(ExchangeMetricNames.TAG_DOMAIN, domain.getSlug())
            .tag(ExchangeMetricNames.TAG_VARIANT, variant.tag())
            .description("The current snapshot version of a catalogue domain and variant")
            .register(meterRegistry);
        perVariant.put(variant, holder);
      }
      versions.put(domain, perVariant);
      AtomicLong bytes = new AtomicLong();
      Gauge.builder(
              ExchangeMetricNames.EXCHANGE_CATALOG_PAGE_BYTES_MAX, bytes, AtomicLong::doubleValue)
          .tag(ExchangeMetricNames.TAG_DOMAIN, domain.getSlug())
          .description("The body size of the largest current page of a catalogue domain")
          .register(meterRegistry);
      maxPageBytes.put(domain, bytes);
    }
  }

  /**
   * Counts one domain's build.
   *
   * @param domain the domain
   * @param outcome what the build did
   */
  void recordBuild(
      @NotNull ExchangeCatalogDomain domain, @NotNull ExchangeCatalogBuildOutcome outcome) {
    meterRegistry
        .counter(
            ExchangeMetricNames.EXCHANGE_CATALOG_SNAPSHOT_BUILDS,
            ExchangeMetricNames.TAG_DOMAIN,
            domain.getSlug(),
            MetricNames.TAG_OUTCOME,
            outcome.getTag())
        .increment();
  }

  /**
   * Publishes a variant's current version.
   *
   * @param domain the domain
   * @param variant the variant
   * @param version the current version
   */
  void publishVersion(
      @NotNull ExchangeCatalogDomain domain,
      @NotNull ExchangeCatalogVariant variant,
      long version) {
    Objects.requireNonNull(Objects.requireNonNull(versions.get(domain)).get(variant)).set(version);
  }

  /**
   * Publishes a domain's largest current page.
   *
   * @param domain the domain
   * @param bytes the largest page body over both variants' current versions
   */
  void publishMaxPageBytes(@NotNull ExchangeCatalogDomain domain, long bytes) {
    Objects.requireNonNull(maxPageBytes.get(domain)).set(bytes);
  }
}
