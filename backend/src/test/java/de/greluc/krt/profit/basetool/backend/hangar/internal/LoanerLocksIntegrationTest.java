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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.HangarMetricNames;
import de.greluc.krt.profit.basetool.backend.hangar.api.LoanerGrantsBusyException;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.support.LockRace;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The two loaner lock levels under concurrency (REQ-HANGAR-036): a member-side write waits a
 * bounded time while a catalogue trigger holds the loaner-grants lock and is refused once the bound
 * runs out, two writes of different members do not wait for each other, two writes of one member
 * do, the repair run waits as long as the trigger runs, and a further member's lock is taken
 * without waiting or not at all.
 */
@SpringBootTest
class LoanerLocksIntegrationTest {

  @Autowired private PlatformTransactionManager transactionManager;
  @Autowired private ShipTypeRepository shipTypes;
  @Autowired private MemberLoaners memberLoaners;
  @Autowired private LoanerLocks loanerLocks;
  @Autowired private MeterRegistry meterRegistry;
  @Autowired private JdbcTemplate jdbc;

  private TransactionTemplate transactions;
  private LockRace race;

  @BeforeEach
  void setUp() {
    transactions = new TransactionTemplate(transactionManager);
    race = new LockRace(transactions, jdbc);
  }

  @AfterEach
  void tearDown() {
    race.close();
  }

  @Test
  void aMemberSideWriteWaitsWhileACatalogueTriggerHoldsTheLoanerGrantsLock() throws Exception {
    LockRace.Held<Integer> trigger = race.hold(null, shipTypes::lockLoanerGrants);

    Future<Void> write = race.startWaiting(null, () -> lockMember(UUID.randomUUID()));

    trigger.commit();
    LockRace.finish(write);
  }

  @Test
  void aMemberSideWriteIsRefusedOnceATriggerHoldsTheLoanerGrantsLockPastTheBound()
      throws Exception {
    LockRace.Held<Integer> trigger = race.hold(null, shipTypes::lockLoanerGrants);
    long refusedBefore = waits(HangarMetricNames.GRANTS_WAIT_REFUSED);
    long start = System.nanoTime();

    Future<Void> write = race.start(null, () -> lockMember(UUID.randomUUID()));

    assertThatThrownBy(() -> LockRace.finish(write))
        .isInstanceOf(ExecutionException.class)
        .hasCauseInstanceOf(LoanerGrantsBusyException.class);
    assertThat(Duration.ofNanos(System.nanoTime() - start))
        .isGreaterThanOrEqualTo(LoanerLocks.GRANTS_WAIT_BOUND)
        .isLessThan(LoanerLocks.GRANTS_WAIT_BOUND.plusSeconds(2));
    assertThat(waits(HangarMetricNames.GRANTS_WAIT_REFUSED)).isEqualTo(refusedBefore + 1);
    trigger.commit();
  }

  @Test
  void theBoundCoversTheGrantsLockAlone_soTheWriteKeepsItsOwnLockTimeoutAndIsTimed() {
    long acquiredBefore = waits(HangarMetricNames.GRANTS_WAIT_ACQUIRED);

    String timeout =
        transactions.execute(_ -> {
          jdbc.execute("SET LOCAL lock_timeout = '250ms'");
          memberLoaners.lock(UUID.randomUUID());
          return jdbc.queryForObject("SELECT current_setting('lock_timeout')", String.class);
        });

    assertThat(timeout).isEqualTo("250ms");
    assertThat(waits(HangarMetricNames.GRANTS_WAIT_ACQUIRED)).isEqualTo(acquiredBefore + 1);
  }

  @Test
  void theRepairRunWaitsPastTheBoundWhileACatalogueTriggerHoldsTheLoanerGrantsLock()
      throws Exception {
    LockRace.Held<Integer> trigger = race.hold(null, shipTypes::lockLoanerGrants);

    Future<Void> repair =
        race.startWaiting(
            null,
            () -> {
              transactions.executeWithoutResult(_ -> memberLoaners.lockWaiting(UUID.randomUUID()));
              return null;
            });
    await("the repair run still waits past the bound")
        .during(LoanerLocks.GRANTS_WAIT_BOUND.plusMillis(500))
        .atMost(LoanerLocks.GRANTS_WAIT_BOUND.plusSeconds(2))
        .until(() -> !repair.isDone());
    trigger.commit();
    LockRace.finish(repair);
  }

  @Test
  void writesOfTwoMembersShareTheGrantsLock_whileTwoWritesOfOneMemberQueue() throws Exception {
    UUID member = UUID.randomUUID();
    LockRace.Held<Void> write = race.hold(null, () -> lockMemberHere(member));

    LockRace.finish(race.start(null, () -> lockMember(UUID.randomUUID())));
    Future<Void> sameMember = race.startWaiting(null, () -> lockMember(member));

    write.commit();
    LockRace.finish(sameMember);
  }

  @Test
  void aFurtherMembersLock_isTakenWhenItIsFreeOrHeldAlready_andNeverWaitedFor() throws Exception {
    UUID own = UUID.randomUUID();
    UUID busy = UUID.randomUUID();
    LockRace.Held<Void> write = race.hold(null, () -> lockMemberHere(busy));

    transactions.executeWithoutResult(_ -> {
      loanerLocks.forMembers(List.of(own));
      loanerLocks.forFurtherMembers(List.of(own, UUID.randomUUID()));
    });
    assertThatThrownBy(() ->
            transactions.executeWithoutResult(
                _ -> loanerLocks.forFurtherMembers(List.of(own, busy))))
        .isInstanceOf(CannotAcquireLockException.class);
    write.commit();
  }

  /**
   * Reads how many members' waits for the loaner-grants lock ended with an outcome.
   *
   * @param outcome {@link HangarMetricNames#GRANTS_WAIT_ACQUIRED} or {@link
   *     HangarMetricNames#GRANTS_WAIT_REFUSED}
   * @return the timer's count
   */
  private long waits(@NotNull String outcome) {
    return meterRegistry
        .get(HangarMetricNames.LOANER_GRANTS_WAIT)
        .tag(MetricNames.TAG_OUTCOME, outcome)
        .timer()
        .count();
  }

  /**
   * Takes a member's loaner locks in a transaction of its own, which commits at once.
   *
   * @param member the member whose write takes the locks
   * @return {@code null}, so the write fits a {@link java.util.function.Supplier}
   */
  private Void lockMember(@NotNull UUID member) {
    transactions.executeWithoutResult(_ -> memberLoaners.lock(member));
    return null;
  }

  /**
   * Takes a member's loaner locks in the transaction the race holds open.
   *
   * @param member the member whose write takes the locks
   * @return {@code null}, so the write fits a {@link java.util.function.Supplier}
   */
  private Void lockMemberHere(@NotNull UUID member) {
    memberLoaners.lock(member);
    return null;
  }
}
