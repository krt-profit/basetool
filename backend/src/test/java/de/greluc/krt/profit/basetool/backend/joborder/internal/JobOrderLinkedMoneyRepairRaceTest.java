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

package de.greluc.krt.profit.basetool.backend.joborder.internal;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrder;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

/**
 * Pins which conflict a Bank replacement answers (REQ-ORDERS-065): facts that moved between its
 * reads are a version conflict, because they prove nothing about an earlier identical request; only
 * a revision another attempt has taken is a business conflict.
 */
@ExtendWith(MockitoExtension.class)
class JobOrderLinkedMoneyRepairRaceTest {

  private static final UUID ORDER = UUID.randomUUID();
  private static final UUID OPERATION = UUID.randomUUID();
  private static final UUID ATTEMPT = UUID.randomUUID();
  private static final ReplaceJobOrderBankAttemptDto TERMS =
      new ReplaceJobOrderBankAttemptDto(1, "17", null, null, null, null, null);

  @Mock private JobOrderLinkedMoneyAttemptRepository attempts;
  @Mock private JobOrderMoneyIdentityLock identity;
  @Mock private JobOrderEditor editor;
  @Mock private JobOrderMoneyAccess access;
  @Mock private JobOrderMoneyLedger ledger;
  @Mock private JobOrderLinkedMoneyQueueImpact queueImpact;
  @Mock private JobOrderLinkedMoneyIndependentRepair independent;
  @Mock private JobOrderLinkedMoneyAttemptRepository.PaymentImpact impact;
  @Mock private JobOrderLinkedMoneyAttempt prior;
  @Mock private JobOrder order;
  @InjectMocks private JobOrderLinkedMoneyRepair repair;

  @BeforeEach
  void observeOneAttempt() {
    when(attempts.latestAttemptId(ORDER, OPERATION)).thenReturn(Optional.of(ATTEMPT));
    when(attempts.identityAccounts(ATTEMPT)).thenReturn(List.of());
    when(attempts.impactOf(ATTEMPT)).thenReturn(Optional.of(impact));
  }

  @Test
  void anOrderThatStartsToNeedTheQueueIsAVersionConflict() {
    editWithQueueLocked(false);
    when(queueImpact.posting(eq(order), any(), any())).thenReturn(true);

    assertThatThrownBy(() -> repair.replace(ORDER, OPERATION, TERMS))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    verifyNoInteractions(independent, ledger);
  }

  @Test
  void accountsThatChangeBeforeTheOrderIsLockedAreAVersionConflict() {
    editWithQueueLocked(true);
    findPriorUnderTheOrderLock();
    when(attempts.identityAccounts(ATTEMPT))
        .thenReturn(List.of())
        .thenReturn(List.of(UUID.randomUUID()));

    assertThatThrownBy(() -> repair.replace(ORDER, OPERATION, TERMS))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    verifyNoInteractions(independent, ledger);
  }

  @Test
  void aRevisionTakenByAnotherAttemptIsABusinessConflict() {
    editWithQueueLocked(true);
    findPriorUnderTheOrderLock();
    when(prior.getRevision()).thenReturn(3L);
    when(access.mayRepair(any(), any(), any(), any())).thenReturn(true);

    assertThatThrownBy(() -> repair.replace(ORDER, OPERATION, TERMS))
        .isInstanceOf(BusinessConflictException.class);
  }

  private void findPriorUnderTheOrderLock() {
    when(order.getId()).thenReturn(ORDER);
    when(attempts.findById(ATTEMPT)).thenReturn(Optional.of(prior));
    when(prior.getId()).thenReturn(ATTEMPT);
  }

  /**
   * Runs the edit's mutation on the locked order.
   *
   * @param locked whether the priority queue was locked before the order
   */
  private void editWithQueueLocked(boolean locked) {
    when(editor.editMoney(eq(ORDER), any(), any()))
        .thenAnswer(call ->
            call.<BiFunction<JobOrder, Boolean, JobOrderEditor.MoneyEdit<JobOrderMoneyOutcome>>>
                    getArgument(2)
                .apply(order, locked)
                .result());
  }
}
