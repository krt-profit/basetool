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

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeDataJob;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeDataJobReader;
import de.greluc.krt.profit.basetool.backend.livesync.api.AdminDashboardLiveSync;
import de.greluc.krt.profit.basetool.backend.platform.api.ScheduledJob;
import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.LoggerFactory;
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
  void theCleanupsStandBehindTheCatalogueJobsAndWaitForTheirFirstRun() {
    stored.deleteAll();

    assertThat(jobs.list())
        .extracting(TradeDataJob::job)
        .containsExactly(
            "uex_price_sync",
            "uex_price_range_sync",
            "uex_distance_sync",
            "uex_jump_point_sync",
            "stop_rating_cleanup",
            "traderoute_flight_cleanup");
    assertThat(jobs.list())
        .endsWith(
            new TradeDataJob("stop_rating_cleanup", 86_400, true, null, null, null, 0),
            new TradeDataJob("traderoute_flight_cleanup", 86_400, true, null, null, null, 0));
  }

  @Test
  void eachRunReplacesTheOneBeforeAndReachesTheOpenPage() {
    assertThat(at(NOW).recorded(JOB, () -> 12)).isEqualTo(12);
    assertThat(jobs.list())
        .contains(new TradeDataJob("stop_rating_cleanup", 86_400, true, NOW, NOW, "SUCCESS", 12));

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
    assertThat(jobs.list())
        .contains(new TradeDataJob("stop_rating_cleanup", 86_400, true, next, next, "FAILED", 0));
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

  @Test
  void aRunThatCannotBeStoredStaysASuccessAndIsLogged() {
    DataJobRunRepository broken = mock(DataJobRunRepository.class);
    doThrow(new IllegalStateException("no database"))
        .when(broken)
        .finished(any(), any(), any(), anyBoolean(), anyLong());
    Logger logger = (Logger) LoggerFactory.getLogger(DataJobRuns.class);
    ListAppender<ILoggingEvent> logged = new ListAppender<>();
    logged.start();
    logger.addAppender(logged);
    try {
      assertThat(new DataJobRuns(broken, liveSync, Clock.systemUTC()).recorded(JOB, () -> 12))
          .isEqualTo(12);
    } finally {
      logger.detachAppender(logged);
    }

    assertThat(logged.list)
        .extracting(ILoggingEvent::getFormattedMessage)
        .singleElement()
        .asString()
        .contains("stop_rating_cleanup");
    verify(liveSync, never()).syncStatusChanged();
  }

  @ParameterizedTest
  @CsvSource({
    "ratings, stop_rating_cleanup, 0 0 */6 * * *, true, 21600",
    "ratings, stop_rating_cleanup, -, false, 0",
    "flight, traderoute_flight_cleanup, 0 0 */6 * * *, true, 21600",
    "flight, traderoute_flight_cleanup, -, false, 0"
  })
  void aCleanupShowsItsConfiguredSchedule(
      String group, String job, String cron, boolean enabled, long interval) {
    RouteDataJobs configured =
        new RouteDataJobs(
            mock(TradeDataJobReader.class),
            mock(DataJobRunRepository.class),
            BoundProperties.bind(TradeRouteProperties.class, group + ".cleanup-cron", cron),
            Clock.fixed(NOW, ZoneOffset.UTC));

    assertThat(configured.list())
        .contains(new TradeDataJob(job, interval, enabled, null, null, null, 0));
  }

  private DataJobRuns at(Instant time) {
    return new DataJobRuns(stored, liveSync, Clock.fixed(time, ZoneOffset.UTC));
  }
}
