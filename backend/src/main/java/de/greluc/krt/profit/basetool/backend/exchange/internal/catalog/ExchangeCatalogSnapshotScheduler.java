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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueFreshnessReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueQuietRunner;
import de.greluc.krt.profit.basetool.backend.platform.api.ScheduledJob;
import de.greluc.krt.profit.basetool.backend.platform.api.TaskMetrics;
import jakarta.annotation.PostConstruct;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Builds every catalogue domain's snapshot every fifteen minutes, but only while no catalogue sync,
 * import or correction holds the catalogue's lock; a skipped tick is retried by the next one
 * (REQ-CATX-006, REQ-CATX-012).
 */
@Component
@ConditionalOnProperty(
    prefix = "app.exchange.catalog-snapshot",
    name = "enabled",
    havingValue = "true",
    matchIfMissing = true)
@Slf4j
@RequiredArgsConstructor
public class ExchangeCatalogSnapshotScheduler {

  /** The holder name a sync that waits for the build logs. */
  static final String LOCK_LABEL = "Exchange catalogue snapshot";

  private final CatalogueQuietRunner quietRunner;
  private final CatalogueFreshnessReader freshnessReader;
  private final List<ExchangeCatalogRowSource> sources;
  private final ExchangeCatalogSnapshotBuilder builder;
  private final ExchangeCatalogVersionRepository versions;
  private final ExchangeCatalogMetrics metrics;
  private final TaskMetrics taskMetrics;
  private final Clock clock;

  /**
   * Builds the snapshots when the catalogue is quiet; a tick the lock refuses records no success,
   * so {@code ScheduledJobStale} notices a build that never gets the lock.
   */
  @Scheduled(
      fixedDelayString = "${app.exchange.catalog-snapshot.build-delay:PT15M}",
      initialDelayString = "${app.exchange.catalog-snapshot.initial-delay:PT2M}")
  public void buildSnapshots() {
    boolean ran =
        quietRunner.runWhileQuiet(
            LOCK_LABEL,
            () ->
                taskMetrics.recordCounting(
                    ScheduledJob.EXCHANGE_CATALOG_SNAPSHOT_BUILD, this::buildAll));
    if (!ran) {
      log.info("Exchange catalogue snapshot build skipped: a catalogue sync holds the lock.");
    }
  }

  /**
   * Builds every domain, each in its own transaction; a failed domain is counted and the others are
   * still built, and every domain that did not fail is marked checked at the tick's start.
   *
   * @return the number of domains that got a new version
   */
  private int buildAll() {
    Instant tickStart = clock.instant();
    publishSourceChanged();
    int changed = 0;
    for (ExchangeCatalogRowSource source : sources) {
      ExchangeCatalogDomain domain = source.domain();
      ExchangeCatalogBuildOutcome outcome;
      try {
        outcome = builder.build(source);
      } catch (RuntimeException e) {
        log.error("Exchange catalogue snapshot build of {} failed", domain.getSlug(), e);
        outcome = ExchangeCatalogBuildOutcome.FAILED;
      }
      metrics.recordBuild(domain, outcome);
      if (outcome != ExchangeCatalogBuildOutcome.FAILED) {
        metrics.markChecked(domain, tickStart);
      }
      if (outcome == ExchangeCatalogBuildOutcome.NEW_VERSION) {
        changed++;
      }
      publishCurrent(domain);
    }
    return changed;
  }

  /**
   * Publishes the later of the latest applied import and the last correction change; nothing before
   * the first applied import.
   */
  private void publishSourceChanged() {
    freshnessReader
        .latestApplied()
        .flatMap(freshness ->
            Stream.of(freshness.appliedAt(), freshness.lastCorrectionChangeAt())
                .filter(Objects::nonNull)
                .max(Comparator.naturalOrder()))
        .ifPresent(metrics::publishSourceChanged);
  }

  /**
   * Publishes the current versions and the largest current page of a domain.
   *
   * @param domain the domain
   */
  private void publishCurrent(@NotNull ExchangeCatalogDomain domain) {
    long maxBytes = 0;
    for (ExchangeCatalogVariant variant : ExchangeCatalogVariant.values()) {
      ExchangeCatalogVersion current =
          versions.findByDomainAndVariantAndSupersededAtIsNull(domain, variant).orElse(null);
      if (current != null) {
        metrics.publishVersion(domain, variant, current.getVersion());
        maxBytes = Math.max(maxBytes, current.getMaxPageBytes());
      }
    }
    metrics.publishMaxPageBytes(domain, maxBytes);
  }

  /**
   * Publishes {@code basetool_scheduled_job_enabled{task="exchange_catalog_snapshot_build"} = 1}.
   */
  @PostConstruct
  void publishEnabledGauge() {
    taskMetrics.markEnabled(ScheduledJob.EXCHANGE_CATALOG_SNAPSHOT_BUILD);
  }
}
