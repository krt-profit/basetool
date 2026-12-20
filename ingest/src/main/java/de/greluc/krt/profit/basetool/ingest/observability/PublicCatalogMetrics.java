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

package de.greluc.krt.profit.basetool.ingest.observability;

import de.greluc.krt.profit.basetool.ingest.config.ExchangePublicCatalogProperties;
import de.greluc.krt.profit.basetool.ingest.contract.PublicCatalogRoutes;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import java.util.List;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * The public catalogue's metrics (REQ-OBS-027): requests by domain and outcome, transfers and bytes
 * by domain, and the switch. Every label comes from a closed set and every series is registered at
 * zero; no label carries an address or a pseudonym.
 */
@Component
@RequiredArgsConstructor
public class PublicCatalogMetrics {

  /** Every {@code domain} label: the served domains and {@code unknown}. */
  public static final @Unmodifiable List<String> DOMAINS =
      Stream.concat(
              PublicCatalogRoutes.DOMAINS.stream(), Stream.of(PublicCatalogRoutes.UNKNOWN_DOMAIN))
          .toList();

  private final MeterRegistry meterRegistry;

  /** The switch the gauge reports. */
  private final ExchangePublicCatalogProperties properties;

  /** Registers every series at zero and the switch gauge. */
  @PostConstruct
  public void register() {
    for (String domain : DOMAINS) {
      for (PublicCatalogOutcome outcome : PublicCatalogOutcome.values()) {
        requests(domain, outcome);
      }
      transfers(domain);
      bytes(domain);
    }
    Gauge.builder(MetricNames.CATALOG_PUBLIC_ENABLED, properties, p -> p.enabled() ? 1.0 : 0.0)
        .description("1 while the public catalogue route is switched on")
        .register(meterRegistry);
  }

  /**
   * Counts one finished public request.
   *
   * @param path the request path without the context path
   * @param outcome how it ended
   * @param entry whether the path is a domain's entry point
   * @param bodyBytes the body bytes written
   */
  public void record(
      @NotNull String path, @NotNull PublicCatalogOutcome outcome, boolean entry, long bodyBytes) {
    String domain = PublicCatalogRoutes.domainOf(path);
    requests(domain, outcome).increment();
    if (outcome == PublicCatalogOutcome.OK) {
      if (entry) {
        transfers(domain).increment();
      }
      bytes(domain).increment(bodyBytes);
    }
  }

  /**
   * Returns one request series, registering it at zero.
   *
   * @param domain the domain label
   * @param outcome the outcome
   * @return the counter
   */
  private @NotNull Counter requests(@NotNull String domain, @NotNull PublicCatalogOutcome outcome) {
    return meterRegistry.counter(
        MetricNames.CATALOG_PUBLIC_REQUESTS,
        MetricNames.TAG_DOMAIN,
        domain,
        MetricNames.TAG_OUTCOME,
        outcome.label());
  }

  /**
   * Returns one transfer series, registering it at zero.
   *
   * @param domain the domain label
   * @return the counter
   */
  private @NotNull Counter transfers(@NotNull String domain) {
    return meterRegistry.counter(
        MetricNames.CATALOG_PUBLIC_TRANSFERS, MetricNames.TAG_DOMAIN, domain);
  }

  /**
   * Returns one byte series, registering it at zero.
   *
   * @param domain the domain label
   * @return the counter
   */
  private @NotNull Counter bytes(@NotNull String domain) {
    return meterRegistry.counter(MetricNames.CATALOG_PUBLIC_BYTES, MetricNames.TAG_DOMAIN, domain);
  }
}
