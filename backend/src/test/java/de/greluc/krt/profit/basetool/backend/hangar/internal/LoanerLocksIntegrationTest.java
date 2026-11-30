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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The two loaner lock levels under concurrency (REQ-HANGAR-036): a member-side write waits while a
 * catalogue trigger holds the loaner-grants lock, two writes of different members do not wait for
 * each other, and two writes of one member do.
 */
@SpringBootTest
class LoanerLocksIntegrationTest {

  /** How long a probe write waits for a lock before it gives up. */
  private static final String PROBE_TIMEOUT = "SET LOCAL lock_timeout = '300ms'";

  @Autowired private PlatformTransactionManager transactionManager;
  @Autowired private ShipTypeRepository shipTypes;
  @Autowired private MemberLoaners memberLoaners;
  @Autowired private JdbcTemplate jdbc;

  private ExecutorService holder;
  private TransactionTemplate transactions;

  @BeforeEach
  void setUp() {
    holder = Executors.newSingleThreadExecutor();
    transactions = new TransactionTemplate(transactionManager);
  }

  @AfterEach
  void tearDown() {
    holder.shutdownNow();
  }

  @Test
  void aMemberSideWriteWaitsWhileACatalogueTriggerHoldsTheLoanerGrantsLock() throws Exception {
    CountDownLatch release = new CountDownLatch(1);
    Future<?> trigger = hold(shipTypes::lockLoanerGrants, release);

    assertThatThrownBy(() -> probe(UUID.randomUUID()))
        .rootCause()
        .hasMessageContaining("lock timeout");

    release.countDown();
    trigger.get(10, TimeUnit.SECONDS);
    assertThatCode(() -> probe(UUID.randomUUID())).doesNotThrowAnyException();
  }

  @Test
  void writesOfTwoMembersShareTheGrantsLock_whileTwoWritesOfOneMemberQueue() throws Exception {
    UUID member = UUID.randomUUID();
    CountDownLatch release = new CountDownLatch(1);
    Future<?> write = hold(() -> memberLoaners.lock(member), release);

    assertThatCode(() -> probe(UUID.randomUUID())).doesNotThrowAnyException();
    assertThatThrownBy(() -> probe(member)).rootCause().hasMessageContaining("lock timeout");

    release.countDown();
    write.get(10, TimeUnit.SECONDS);
  }

  /**
   * Takes a lock in a transaction of another thread and holds it until released.
   *
   * @param lock what takes the lock
   * @param release counted down to end the transaction
   * @return the holding thread's work
   * @throws InterruptedException when the wait for the lock is interrupted
   */
  private Future<?> hold(@NotNull Runnable lock, @NotNull CountDownLatch release)
      throws InterruptedException {
    CountDownLatch held = new CountDownLatch(1);
    Future<?> work =
        holder.submit(() ->
            transactions.executeWithoutResult(_ -> {
              lock.run();
              held.countDown();
              try {
                release.await(10, TimeUnit.SECONDS);
              } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
              }
            }));
    held.await(10, TimeUnit.SECONDS);
    return work;
  }

  /**
   * Takes a member's loaner locks in a transaction of its own that waits at most briefly.
   *
   * @param member the member
   */
  private void probe(@NotNull UUID member) {
    transactions.executeWithoutResult(_ -> {
      jdbc.execute(PROBE_TIMEOUT);
      memberLoaners.lock(member);
    });
  }
}
