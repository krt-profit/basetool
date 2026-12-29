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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeDataJob;
import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The jobs behind the route data as the admin page lists them (REQ-TRADE-167). */
class StoredTradeDataJobsTest {

  private static final Instant STARTED = Instant.parse("2954-06-15T12:00:00Z");

  private final ExternalSyncRunRepository runs = mock(ExternalSyncRunRepository.class);
  private final StoredTradeDataJobs reader =
      new StoredTradeDataJobs(
          runs,
          BoundProperties.defaults(CommodityPriceProperties.class),
          BoundProperties.defaults(PriceRangeProperties.class),
          BoundProperties.defaults(UexProperties.class));

  @Test
  void eachJobCarriesItsScheduleAndItsLastRun() {
    when(runs.findLatestAttempts())
        .thenReturn(
            List.of(
                run(SyncSourceSystem.UEX, SyncAggregate.COMMODITY_PRICE, SyncRunStatus.PARTIAL),
                run(SyncSourceSystem.UEX, SyncAggregate.CATALOGUE, SyncRunStatus.SUCCESS),
                run(SyncSourceSystem.SCWIKI, SyncAggregate.CATALOGUE, SyncRunStatus.FAILED)));

    assertThat(reader.jobs())
        .containsExactly(
            new TradeDataJob(
                "uex_price_sync", 3_600, true, STARTED, STARTED.plusSeconds(9), "PARTIAL", 12),
            new TradeDataJob("uex_price_range_sync", 21_600, true, null, null, null, 0),
            new TradeDataJob("uex_distance_sync", 86_400, true, null, null, null, 0),
            new TradeDataJob("uex_jump_point_sync", 86_400, true, null, null, null, 0));
  }

  private static ExternalSyncRun run(
      SyncSourceSystem source, SyncAggregate aggregate, SyncRunStatus status) {
    ExternalSyncRun run = new ExternalSyncRun();
    run.setSourceSystem(source);
    run.setAggregate(aggregate);
    run.setStatus(status);
    run.setStartedAt(STARTED);
    run.setFinishedAt(STARTED.plusSeconds(9));
    run.setApplied(12);
    return run;
  }
}
