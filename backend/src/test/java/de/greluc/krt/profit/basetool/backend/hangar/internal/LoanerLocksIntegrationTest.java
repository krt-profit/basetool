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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.support.LockRace;
import java.util.UUID;
import java.util.concurrent.Future;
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

  @Autowired private PlatformTransactionManager transactionManager;
  @Autowired private ShipTypeRepository shipTypes;
  @Autowired private MemberLoaners memberLoaners;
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
  void writesOfTwoMembersShareTheGrantsLock_whileTwoWritesOfOneMemberQueue() throws Exception {
    UUID member = UUID.randomUUID();
    LockRace.Held<Void> write = race.hold(null, () -> lockMemberHere(member));

    LockRace.finish(race.start(null, () -> lockMember(UUID.randomUUID())));
    Future<Void> sameMember = race.startWaiting(null, () -> lockMember(member));

    write.commit();
    LockRace.finish(sameMember);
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
