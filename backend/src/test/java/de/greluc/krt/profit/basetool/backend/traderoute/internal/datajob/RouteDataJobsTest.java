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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.datajob;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeDataJob;
import de.greluc.krt.profit.basetool.backend.livesync.api.AdminDashboardLiveSync;
import de.greluc.krt.profit.basetool.backend.platform.api.ScheduledJob;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** The jobs behind the route data with their last run (REQ-TRADE-167). */
@SpringBootTest
@Transactional
class RouteDataJobsTest {

  private static final Instant NOW = Instant.parse("2954-06-15T03:40:00Z");
  private static final ScheduledJob JOB = ScheduledJob.STOP_RATING_CLEANUP;

  @Autowired private RouteDataJobs jobs;
  @Autowired private DataJobRunRepository stored;

  private final AdminDashboardLiveSync liveSync = mock(AdminDashboardLiveSync.class);

  @Test
  void theCleanupStandsBehindTheCatalogueJobsAndWaitsForItsFirstRun() {
    stored.deleteAll();

    assertThat(jobs.list())
        .extracting(TradeDataJob::job)
        .containsExactly(
            "uex_price_sync", "uex_distance_sync", "uex_jump_point_sync", "stop_rating_cleanup");
    assertThat(jobs.list().getLast())
        .isEqualTo(new TradeDataJob("stop_rating_cleanup", 86_400, true, null, null, null, 0));
  }

  @Test
  void eachRunReplacesTheOneBeforeAndReachesTheOpenPage() {
    assertThat(at(NOW).recorded(JOB, () -> 12)).isEqualTo(12);
    assertThat(jobs.list().getLast())
        .isEqualTo(new TradeDataJob("stop_rating_cleanup", 86_400, true, NOW, NOW, "SUCCESS", 12));

    IllegalStateException failure = new IllegalStateException("planted");
    Instant next = NOW.plusSeconds(86_400);
    assertThatThrownBy(() ->
            at(next)
                .recorded(
                    JOB,
                    () -> {
                      throw failure;
                    }))
        .isSameAs(failure);
    assertThat(jobs.list().getLast())
        .isEqualTo(new TradeDataJob("stop_rating_cleanup", 86_400, true, next, next, "FAILED", 0));
    verify(liveSync, times(2)).syncStatusChanged();
  }

  @Test
  void anUnstoredFailureKeepsTheReasonOfTheRun() {
    DataJobRunRepository broken = mock(DataJobRunRepository.class);
    IllegalStateException unstored = new IllegalStateException("no database");
    doThrow(unstored).when(broken).finished(any(), any(), any(), anyBoolean(), anyLong());
    IllegalStateException failure = new IllegalStateException("planted");

    assertThatThrownBy(() ->
            new DataJobRuns(broken, liveSync, Clock.systemUTC())
                .recorded(
                    JOB,
                    () -> {
                      throw failure;
                    }))
        .isSameAs(failure)
        .hasSuppressedException(unstored);
    verify(liveSync, never()).syncStatusChanged();
  }

  private DataJobRuns at(Instant time) {
    return new DataJobRuns(stored, liveSync, Clock.fixed(time, ZoneOffset.UTC));
  }
}
