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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueQuietRunner;
import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeMetricNames;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.platform.api.TaskMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** The fifteen-minute snapshot build and its measurements (REQ-CATX-006, REQ-CATX-012). */
@ExtendWith(MockitoExtension.class)
class ExchangeCatalogSnapshotSchedulerTest {

  @Mock private CatalogueQuietRunner quietRunner;
  @Mock private ExchangeCatalogSnapshotBuilder builder;
  @Mock private ExchangeCatalogRowSource source;
  @Mock private ExchangeCatalogVersionRepository versions;

  private final MeterRegistry meterRegistry = new SimpleMeterRegistry();

  @Test
  void aTickWhileASyncHoldsTheCatalogueLockBuildsNothingAndRecordsNoSuccess() {
    when(quietRunner.runWhileQuiet(anyString(), any())).thenReturn(false);

    scheduler().buildSnapshots();

    verifyNoInteractions(builder);
    assertThat(meterRegistry.find(MetricNames.SCHEDULED_JOB_LAST_SUCCESS).gauges()).isEmpty();
  }

  @Test
  void aQuietTickBuildsEveryDomainAndCountsTheOutcome() {
    runTasks();
    when(source.domain()).thenReturn(ExchangeCatalogDomain.MANUFACTURERS);
    when(builder.build(source)).thenReturn(ExchangeCatalogBuildOutcome.NEW_VERSION);
    ExchangeCatalogVersion current = new ExchangeCatalogVersion();
    current.setVersion(3L);
    current.setMaxPageBytes(4_096);
    when(versions.findByDomainAndVariantAndSupersededAtIsNull(any(), any()))
        .thenReturn(Optional.of(current));

    scheduler().buildSnapshots();

    assertThat(builds("new_version")).isEqualTo(1.0);
    assertThat(
            meterRegistry
                .get(ExchangeMetricNames.EXCHANGE_CATALOG_SNAPSHOT_VERSION)
                .tag(ExchangeMetricNames.TAG_DOMAIN, "manufacturers")
                .tag(ExchangeMetricNames.TAG_VARIANT, "member")
                .gauge()
                .value())
        .isEqualTo(3.0);
    assertThat(
            meterRegistry
                .get(ExchangeMetricNames.EXCHANGE_CATALOG_PAGE_BYTES_MAX)
                .tag(ExchangeMetricNames.TAG_DOMAIN, "manufacturers")
                .gauge()
                .value())
        .isEqualTo(4_096.0);
  }

  @Test
  void aFailedDomainIsCountedAsFailedWithoutStoppingTheTick() {
    runTasks();
    when(source.domain()).thenReturn(ExchangeCatalogDomain.MANUFACTURERS);
    when(builder.build(source)).thenThrow(new ExchangeCatalogBuildException("too large"));
    lenient()
        .when(versions.findByDomainAndVariantAndSupersededAtIsNull(any(), any()))
        .thenReturn(Optional.empty());

    scheduler().buildSnapshots();

    verify(builder).build(source);
    assertThat(builds("failed")).isEqualTo(1.0);
  }

  private void runTasks() {
    when(quietRunner.runWhileQuiet(anyString(), any()))
        .thenAnswer(invocation -> {
          invocation.<Runnable>getArgument(1).run();
          return true;
        });
  }

  private double builds(String outcome) {
    return meterRegistry
        .get(ExchangeMetricNames.EXCHANGE_CATALOG_SNAPSHOT_BUILDS)
        .tag(ExchangeMetricNames.TAG_DOMAIN, "manufacturers")
        .tag(MetricNames.TAG_OUTCOME, outcome)
        .counter()
        .count();
  }

  private ExchangeCatalogSnapshotScheduler scheduler() {
    return new ExchangeCatalogSnapshotScheduler(
        quietRunner,
        List.of(source),
        builder,
        versions,
        new ExchangeCatalogMetrics(meterRegistry),
        new TaskMetrics(meterRegistry));
  }
}
