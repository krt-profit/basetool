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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.support.LockRace;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A P4K write of ship-type GUIDs takes the loaner-grants lock before its first ship-type write, the
 * order every catalogue trigger keeps (REQ-HANGAR-031): a concept-ship override, which takes the
 * lock first and then writes a ship type, waits for the whole P4K write instead of deadlocking
 * against a ship-type row the write already changed.
 */
@SpringBootTest
class P4kConceptMarksLockOrderIntegrationTest {

  @Autowired private P4kConceptMarks conceptMarks;
  @Autowired private ShipTypeRepository shipTypes;
  @Autowired private PlatformTransactionManager transactionManager;
  @Autowired private JdbcTemplate jdbc;

  @Test
  void anOverrideWaitsForTheLoanerGrantsLockFromTheStartOfAP4kWrite() throws Exception {
    TransactionTemplate transactions = new TransactionTemplate(transactionManager);
    try (LockRace race = new LockRace(transactions, jdbc)) {
      LockRace.Held<P4kConceptMarks.GuidHolders> p4kWrite = race.hold(null, conceptMarks::before);

      Future<Integer> override =
          race.startWaiting(null, () -> transactions.execute(_ -> shipTypes.lockLoanerGrants()));

      p4kWrite.commit();
      LockRace.finish(override);
    }
  }
}
