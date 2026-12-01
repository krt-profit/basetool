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
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.PendingConceptMarks;
import de.greluc.krt.profit.basetool.backend.hangar.api.HangarMetricNames;
import de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerReconcile.MemberChange;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The repair run's failure contract (REQ-HANGAR-036): it settles the pending P4K concept marks
 * before the members, a member whose repair fails does not stop the others, whose repairs are
 * counted, a failed settlement does not stop the members either, and the run fails once they are
 * done, so the job records a failed run. The run waits for the loaner locks instead of being
 * refused, and a member whose loaners it changed has the units of their concept ships refreshed
 * (REQ-HANGAR-013).
 */
@ExtendWith(MockitoExtension.class)
class LoanerRepairRunTest {

  private static final UUID FAILING = new UUID(0, 1);
  private static final UUID DRIFTED = new UUID(0, 2);
  private static final UUID LOANER_TYPE = new UUID(0, 3);

  @Mock private LoanerHoldings holdings;
  @Mock private MemberLoaners memberLoaners;
  @Mock private PlatformTransactionManager transactionManager;
  @Mock private PendingConceptMarks pendingConceptMarks;
  @Mock private HangarLoanerGrantsLiveSync grantsLiveSync;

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
            new TransactionTemplate(transactionManager),
            pendingConceptMarks,
            grantsLiveSync);
  }

  @Test
  void aRepairThatChangesAMembersLoanersRefreshesTheUnitsOfTheirConceptShips() {
    when(holdings.affectedMembers()).thenReturn(Set.of(DRIFTED));
    when(memberLoaners.settle(DRIFTED, LoanerTrigger.REPAIR))
        .thenReturn(
            new LoanerReconcile(
                Map.of(DRIFTED, new MemberChange(Set.of(), Set.of(LOANER_TYPE), 0))));

    run.repairAll();

    verify(grantsLiveSync).memberRepaired(DRIFTED);
  }

  @Test
  void aMemberWhoseLoanersMatchRefreshesNoUnitOverview() {
    when(holdings.affectedMembers()).thenReturn(Set.of(DRIFTED));
    when(memberLoaners.settle(DRIFTED, LoanerTrigger.REPAIR))
        .thenReturn(new LoanerReconcile(Map.of()));

    run.repairAll();

    verifyNoInteractions(grantsLiveSync);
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

    verify(memberLoaners).lockWaiting(DRIFTED);
    verify(memberLoaners, never()).lock(DRIFTED);
    assertThat(
            registry
                .get(HangarMetricNames.LOANER_REPAIRS)
                .tag(HangarMetricNames.TAG_CHANGE, HangarMetricNames.LOANER_CHANGE_ADDED)
                .counter()
                .count())
        .isEqualTo(1.0);
  }

  @Test
  void thePendingConceptMarksAreSettledBeforeTheMembersAreRepaired() {
    when(pendingConceptMarks.settlePending()).thenReturn(true);
    when(holdings.affectedMembers()).thenReturn(Set.of(DRIFTED));
    when(memberLoaners.settle(DRIFTED, LoanerTrigger.REPAIR))
        .thenReturn(new LoanerReconcile(Map.of()));

    assertThat(run.repairAll()).isEqualTo(1);

    InOrder order = inOrder(pendingConceptMarks, holdings, memberLoaners);
    order.verify(pendingConceptMarks).settlePending();
    order.verify(holdings).affectedMembers();
    order.verify(memberLoaners).lockWaiting(DRIFTED);
  }

  @Test
  void aFailedSettlementOfThePendingMarksLeavesTheMembersToBeRepaired_andTheRunFails() {
    when(pendingConceptMarks.settlePending())
        .thenThrow(new IllegalStateException("settlement failed"));
    when(holdings.affectedMembers()).thenReturn(Set.of(DRIFTED));
    when(memberLoaners.settle(DRIFTED, LoanerTrigger.REPAIR))
        .thenReturn(new LoanerReconcile(Map.of()));

    assertThatThrownBy(run::repairAll)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageStartingWith("The pending P4K concept marks could not be settled");

    verify(memberLoaners).settle(DRIFTED, LoanerTrigger.REPAIR);
  }
}
