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
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.platform.api.ScheduledJob;
import de.greluc.krt.profit.basetool.backend.platform.api.TaskMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** The seven-day readability of a superseded version and its nightly purge (REQ-CATX-007). */
@ExtendWith(MockitoExtension.class)
class ExchangeCatalogRetentionTaskTest {

  private static final Instant NOW = Instant.parse("2026-12-20T03:40:00Z");

  private static final Duration SEVEN_DAYS = Duration.ofDays(7);

  @Mock private ExchangeCatalogVersionRepository versions;

  private final MeterRegistry meterRegistry = new SimpleMeterRegistry();

  @Test
  void theCurrentVersionNeverExpires() {
    assertThat(ExchangeCatalogRetention.expired(null, NOW)).isFalse();
  }

  @Test
  void aSupersededVersionIsReadableUntilExactlySevenDaysHavePassed() {
    Instant superseded = NOW.minus(SEVEN_DAYS);

    assertThat(ExchangeCatalogRetention.expired(superseded.plusMillis(1), NOW)).isFalse();
    assertThat(ExchangeCatalogRetention.expired(superseded, NOW)).isTrue();
  }

  @Test
  void thePurgeDeletesTheVersionsSupersededBeforeTheSevenDayCutoffAndCountsThem() {
    when(versions.deleteSupersededBefore(NOW.minus(SEVEN_DAYS))).thenReturn(3);

    task().purgeExpiredVersions();

    verify(versions).deleteSupersededBefore(NOW.minus(SEVEN_DAYS));
    assertThat(
            meterRegistry
                .get(MetricNames.SCHEDULED_JOB_ITEMS)
                .tag(MetricNames.TAG_JOB, ScheduledJob.EXCHANGE_CATALOG_SNAPSHOT_RETENTION.label())
                .counter()
                .count())
        .isEqualTo(3.0);
  }

  @Test
  void aFailedPurgeIsSwallowedSoTheSchedulerSurvives() {
    when(versions.deleteSupersededBefore(any())).thenThrow(new IllegalStateException("db down"));

    assertThatCode(() -> task().purgeExpiredVersions()).doesNotThrowAnyException();
  }

  private ExchangeCatalogRetentionTask task() {
    return new ExchangeCatalogRetentionTask(
        versions, new TaskMetrics(meterRegistry), Clock.fixed(NOW, ZoneOffset.UTC));
  }
}
