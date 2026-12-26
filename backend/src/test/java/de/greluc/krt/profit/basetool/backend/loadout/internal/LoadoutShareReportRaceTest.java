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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Two members who report the same share at once: the second waits, so one is the first. */
@SpringBootTest
class LoadoutShareReportRaceTest {

  private static final int TIMEOUT_SECONDS = 30;

  @Autowired private LoadoutShareReportService service;
  @Autowired private LoadoutCommands loadouts;
  @Autowired private LoadoutShareService sharing;
  @Autowired private PlatformTransactionManager transactions;
  @Autowired private ApplicationContext context;
  @Autowired private JdbcTemplate jdbc;

  /** Removes the members with their ships, loadouts, shares and reports. */
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  @Test
  void theSecondReport_waitsForTheFirst_andBothAreKept() throws Exception {
    HangarFixtures members =
        HangarFixtures.of(context)
            .withTag("ReportRace" + UUID.randomUUID())
            .withCommitted(committed);
    User owner = members.user("owner");
    User one = members.user("one");
    User two = members.user("two");
    UUID ship =
        members
            .ship(
                owner,
                new TransactionTemplate(transactions)
                    .execute(_ ->
                        LoadoutFixtures.of(context).withPorts(members.shipType("Gladius", true))))
            .getId();
    UUID loadout =
        loadouts.create(owner.getId(), ship, new LoadoutCreateRequest("Escort", null)).id();
    String code = sharing.share(owner.getId(), loadout).code();
    CountDownLatch written = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
      Future<?> first =
          pool.submit(() ->
              new TransactionTemplate(transactions)
                  .executeWithoutResult(_ -> {
                    service.report(one.getId(), new LoadoutShareReportRequest(code, null));
                    written.countDown();
                    await(release);
                  }));
      try {
        assertThat(written.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
        Future<?> second =
            pool.submit(
                () -> service.report(two.getId(), new LoadoutShareReportRequest(code, null)));
        Awaitility.await().atMost(TIMEOUT_SECONDS, TimeUnit.SECONDS).until(this::someoneWaits);
        release.countDown();
        first.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        second.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
      } finally {
        release.countDown();
      }
    }

    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM loadout_share_report WHERE loadout_id = ?",
                Long.class,
                loadout))
        .isEqualTo(2);
  }

  private boolean someoneWaits() {
    Long waiting =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock'"
                + " AND query LIKE '%ship_loadout%FOR NO KEY UPDATE%'",
            Long.class);
    return waiting != null && waiting > 0;
  }

  private static void await(CountDownLatch latch) {
    try {
      assertThat(latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(interrupted);
    }
  }
}
