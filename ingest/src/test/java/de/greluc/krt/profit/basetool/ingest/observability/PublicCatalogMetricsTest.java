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

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.ingest.support.PublicCatalogTestProperties;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/**
 * The public catalogue's metrics (REQ-OBS-027): every domain and outcome pair, the transfers and
 * the bytes registered at zero, a transfer counted only for a {@code 200} entry point, the switch
 * as a gauge, and no label beyond the closed {@code domain} and {@code outcome} sets.
 */
class PublicCatalogMetricsTest {

  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

  @Test
  void everySeriesIsRegisteredAtZero() {
    metrics(true);

    for (String domain : Set.of("manufacturers", "items", "unknown")) {
      for (PublicCatalogOutcome outcome : PublicCatalogOutcome.values()) {
        assertThat(requests(domain, outcome.label())).as(domain + "/" + outcome).isZero();
      }
      assertThat(counter(MetricNames.CATALOG_PUBLIC_TRANSFERS, domain)).isZero();
      assertThat(counter(MetricNames.CATALOG_PUBLIC_BYTES, domain)).isZero();
    }
    assertThat(PublicCatalogOutcome.values())
        .extracting(PublicCatalogOutcome::label)
        .containsExactly(
            "ok",
            "not_modified",
            "not_found",
            "gone",
            "rate_limited",
            "quota_exceeded",
            "busy",
            "disabled",
            "unavailable",
            "failed",
            "contract_broken");
  }

  @Test
  void theGaugeReportsTheSwitch() {
    metrics(true);
    SimpleMeterRegistry off = new SimpleMeterRegistry();
    new PublicCatalogMetrics(off, PublicCatalogTestProperties.of(false)).register();

    assertThat(registry.get(MetricNames.CATALOG_PUBLIC_ENABLED).gauge().value()).isEqualTo(1.0);
    assertThat(off.get(MetricNames.CATALOG_PUBLIC_ENABLED).gauge().value()).isZero();
  }

  @Test
  void anEntryAnsweredOkIsATransferAndEveryOkCountsItsBytes() {
    PublicCatalogMetrics metrics = metrics(true);

    metrics.record("/catalog/v1/public/items", PublicCatalogOutcome.OK, true, 1000);
    metrics.record("/catalog/v1/public/items/v/3/1", PublicCatalogOutcome.OK, false, 500);
    metrics.record("/catalog/v1/public/items", PublicCatalogOutcome.NOT_MODIFIED, true, 0);
    metrics.record(
        "/catalog/v1/public/manufacturers", PublicCatalogOutcome.QUOTA_EXCEEDED, true, 120);

    assertThat(requests("items", "ok")).isEqualTo(2.0);
    assertThat(requests("items", "not_modified")).isEqualTo(1.0);
    assertThat(requests("manufacturers", "quota_exceeded")).isEqualTo(1.0);
    assertThat(counter(MetricNames.CATALOG_PUBLIC_TRANSFERS, "items")).isEqualTo(1.0);
    assertThat(counter(MetricNames.CATALOG_PUBLIC_TRANSFERS, "manufacturers")).isZero();
    assertThat(counter(MetricNames.CATALOG_PUBLIC_BYTES, "items")).isEqualTo(1500.0);
    assertThat(counter(MetricNames.CATALOG_PUBLIC_BYTES, "manufacturers")).isZero();
  }

  @Test
  void aPathNamingNoDomainIsCountedAsUnknown() {
    PublicCatalogMetrics metrics = metrics(true);

    metrics.record("/catalog/v1/public/203.0.113.7", PublicCatalogOutcome.NOT_FOUND, false, 0);
    metrics.record("/catalog/v1/public/%69tems", PublicCatalogOutcome.OK, true, 10);

    assertThat(requests("unknown", "not_found")).isEqualTo(1.0);
    assertThat(requests("items", "ok")).isEqualTo(1.0);
  }

  @Test
  void noSeriesCarriesALabelBeyondTheDomainAndTheOutcome() {
    PublicCatalogMetrics metrics = metrics(true);
    metrics.record("/catalog/v1/public/2001:db8::1", PublicCatalogOutcome.RATE_LIMITED, false, 0);

    Set<Meter> meters =
        registry.getMeters().stream()
            .filter(meter -> meter.getId().getName().startsWith("basetool.ingest.catalog.public"))
            .collect(Collectors.toSet());
    Set<String> keys =
        meters.stream()
            .flatMap(meter -> meter.getId().getTags().stream())
            .map(Tag::getKey)
            .collect(Collectors.toSet());
    Set<String> domains =
        meters.stream()
            .map(meter -> meter.getId().getTag(MetricNames.TAG_DOMAIN))
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());

    assertThat(keys).containsExactlyInAnyOrder(MetricNames.TAG_DOMAIN, MetricNames.TAG_OUTCOME);
    assertThat(domains).containsExactlyInAnyOrder("manufacturers", "items", "unknown");
    assertThat(meters).hasSize(3 * PublicCatalogOutcome.values().length + 3 * 2 + 1);
  }

  /**
   * Builds and registers the metrics.
   *
   * @param enabled the switch
   * @return the metrics
   */
  private PublicCatalogMetrics metrics(boolean enabled) {
    PublicCatalogMetrics metrics =
        new PublicCatalogMetrics(registry, PublicCatalogTestProperties.of(enabled));
    metrics.register();
    return metrics;
  }

  /**
   * Reads one request series.
   *
   * @param domain the domain label
   * @param outcome the outcome label
   * @return its count
   */
  private double requests(String domain, String outcome) {
    return registry
        .get(MetricNames.CATALOG_PUBLIC_REQUESTS)
        .tags(MetricNames.TAG_DOMAIN, domain, MetricNames.TAG_OUTCOME, outcome)
        .counter()
        .count();
  }

  /**
   * Reads one per-domain counter.
   *
   * @param name the metric
   * @param domain the domain label
   * @return its count
   */
  private double counter(String name, String domain) {
    return registry.get(name).tags(MetricNames.TAG_DOMAIN, domain).counter().count();
  }
}
