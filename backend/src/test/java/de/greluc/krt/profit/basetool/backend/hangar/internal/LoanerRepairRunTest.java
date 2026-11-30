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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.hangar.api.HangarMetricNames;
import de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerReconcile.MemberChange;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The repair run's failure contract (REQ-HANGAR-036): a member whose repair fails does not stop the
 * others, whose repairs are counted, and the run fails once they are done, so the job records a
 * failed run.
 */
@ExtendWith(MockitoExtension.class)
class LoanerRepairRunTest {

  private static final UUID FAILING = new UUID(0, 1);
  private static final UUID DRIFTED = new UUID(0, 2);
  private static final UUID LOANER_TYPE = new UUID(0, 3);

  @Mock private LoanerHoldings holdings;
  @Mock private MemberLoaners memberLoaners;
  @Mock private PlatformTransactionManager transactionManager;

  private SimpleMeterRegistry registry;
  private LoanerRepairRun run;

  @BeforeEach
  void setUp() {
    registry = new SimpleMeterRegistry();
    run =
        new LoanerRepairRun(
            holdings,
            memberLoaners,
            new LoanerMetrics(registry),
            new TransactionTemplate(transactionManager));
  }

  @Test
  void aFailedMemberIsSkipped_theOthersAreRepairedAndCounted_andTheRunFailsAfterwards() {
    when(holdings.affectedMembers()).thenReturn(Set.of(DRIFTED, FAILING));
    when(memberLoaners.settle(FAILING, LoanerTrigger.REPAIR))
        .thenThrow(new IllegalStateException("deadlock detected"));
    when(memberLoaners.settle(DRIFTED, LoanerTrigger.REPAIR))
        .thenReturn(
            new LoanerReconcile(
                Map.of(DRIFTED, new MemberChange(Set.of(LOANER_TYPE), Set.of(), 0))));

    assertThatThrownBy(run::repairAll)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageStartingWith("1 member(s)");

    verify(memberLoaners).lock(DRIFTED);
    assertThat(
            registry
                .get(HangarMetricNames.LOANER_REPAIRS)
                .tag(HangarMetricNames.TAG_CHANGE, HangarMetricNames.LOANER_CHANGE_ADDED)
                .counter()
                .count())
        .isEqualTo(1.0);
  }
}
