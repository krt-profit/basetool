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
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The snapshot build's meters (REQ-CATX-012): the builds per domain and outcome, the current
 * version per domain and variant, the largest current page per domain, when each domain was last
 * checked and when the catalogue last changed.
 */
@Component
public class ExchangeCatalogMetrics {

  /** The builds per domain and outcome, registered at 0 so the first build shows in a rate. */
  private final Map<ExchangeCatalogDomain, Map<ExchangeCatalogBuildOutcome, Counter>> builds =
      new EnumMap<>(ExchangeCatalogDomain.class);

  /** The current version per domain and variant, 0 before the first build. */
  private final Map<ExchangeCatalogDomain, Map<ExchangeCatalogVariant, AtomicLong>> versions =
      new EnumMap<>(ExchangeCatalogDomain.class);

  /** The largest current page per domain, in bytes. */
  private final Map<ExchangeCatalogDomain, AtomicLong> maxPageBytes =
      new EnumMap<>(ExchangeCatalogDomain.class);

  /** Epoch seconds of each domain's last build that did not fail, 0 before the first. */
  private final Map<ExchangeCatalogDomain, AtomicLong> checkedAt =
      new EnumMap<>(ExchangeCatalogDomain.class);

  /** Epoch seconds of the catalogue's last import or correction change, 0 before the first. */
  private final AtomicLong sourceChangedAt = new AtomicLong();

  /**
   * Registers the meters of every domain, outcome and variant.
   *
   * @param meterRegistry the registry
   */
  public ExchangeCatalogMetrics(@NotNull MeterRegistry meterRegistry) {
    for (ExchangeCatalogDomain domain : ExchangeCatalogDomain.values()) {
      builds.put(domain, registerBuilds(meterRegistry, domain));
      versions.put(domain, registerVersions(meterRegistry, domain));
      maxPageBytes.put(
          domain,
          registerDomainGauge(
              meterRegistry,
              ExchangeMetricNames.EXCHANGE_CATALOG_PAGE_BYTES_MAX,
              domain,
              "The body size of the largest current page of a catalogue domain",
              null));
      checkedAt.put(
          domain,
          registerDomainGauge(
              meterRegistry,
              ExchangeMetricNames.EXCHANGE_CATALOG_SNAPSHOT_CHECKED,
              domain,
              "Epoch seconds of the last snapshot build of a catalogue domain that did not fail",
              MetricNames.UNIT_SECONDS));
    }
    Gauge.builder(
            ExchangeMetricNames.EXCHANGE_CATALOG_SOURCE_CHANGED,
            sourceChangedAt,
            AtomicLong::doubleValue)
        .baseUnit(MetricNames.UNIT_SECONDS)
        .description(
            "Epoch seconds of the catalogue's last applied P4K import or correction change")
        .register(meterRegistry);
  }

  /**
   * Registers one domain's build counters, one per outcome.
   *
   * @param meterRegistry the registry
   * @param domain the domain
   * @return the counters by outcome
   */
  @NotNull
  private static Map<ExchangeCatalogBuildOutcome, Counter> registerBuilds(
      @NotNull MeterRegistry meterRegistry, @NotNull ExchangeCatalogDomain domain) {
    Map<ExchangeCatalogBuildOutcome, Counter> perOutcome =
        new EnumMap<>(ExchangeCatalogBuildOutcome.class);
    for (ExchangeCatalogBuildOutcome outcome : ExchangeCatalogBuildOutcome.values()) {
      perOutcome.put(
          outcome,
          Counter.builder(ExchangeMetricNames.EXCHANGE_CATALOG_SNAPSHOT_BUILDS)
              .tag(ExchangeMetricNames.TAG_DOMAIN, domain.getSlug())
              .tag(MetricNames.TAG_OUTCOME, outcome.getTag())
              .description("The snapshot builds of a catalogue domain by outcome")
              .register(meterRegistry));
    }
    return perOutcome;
  }

  /**
   * Registers one domain's version gauges, one per variant.
   *
   * @param meterRegistry the registry
   * @param domain the domain
   * @return the version holders by variant
   */
  @NotNull
  private static Map<ExchangeCatalogVariant, AtomicLong> registerVersions(
      @NotNull MeterRegistry meterRegistry, @NotNull ExchangeCatalogDomain domain) {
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
    return perVariant;
  }

  /**
   * Registers a gauge tagged with one domain.
   *
   * @param meterRegistry the registry
   * @param name the metric name
   * @param domain the domain
   * @param description the gauge's description
   * @param baseUnit the base unit, or {@code null} for none
   * @return the gauge's holder, starting at 0
   */
  @NotNull
  private static AtomicLong registerDomainGauge(
      @NotNull MeterRegistry meterRegistry,
      @NotNull String name,
      @NotNull ExchangeCatalogDomain domain,
      @NotNull String description,
      @Nullable String baseUnit) {
    AtomicLong holder = new AtomicLong();
    Gauge.builder(name, holder, AtomicLong::doubleValue)
        .tag(ExchangeMetricNames.TAG_DOMAIN, domain.getSlug())
        .baseUnit(baseUnit)
        .description(description)
        .register(meterRegistry);
    return holder;
  }

  /**
   * Counts one domain's build.
   *
   * @param domain the domain
   * @param outcome what the build did
   */
  void recordBuild(
      @NotNull ExchangeCatalogDomain domain, @NotNull ExchangeCatalogBuildOutcome outcome) {
    Objects.requireNonNull(Objects.requireNonNull(builds.get(domain)).get(outcome)).increment();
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

  /**
   * Publishes when a domain's build last ran without failing.
   *
   * @param domain the domain
   * @param at the start of the tick that built it
   */
  void markChecked(@NotNull ExchangeCatalogDomain domain, @NotNull Instant at) {
    Objects.requireNonNull(checkedAt.get(domain)).set(at.getEpochSecond());
  }

  /**
   * Publishes when the catalogue's source data last changed.
   *
   * @param at the later of the latest applied import and the last correction change
   */
  void publishSourceChanged(@NotNull Instant at) {
    sourceChangedAt.set(at.getEpochSecond());
  }
}
