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

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Settlements of a P4K APPLY that the loaner tests of several modules share (REQ-HANGAR-036,
 * ADR-0421 amendment 1).
 */
public final class P4kLoanerSettlementFixtures {

  /** Non-instantiable static-helper holder. */
  private P4kLoanerSettlementFixtures() {}

  /**
   * Builds a settlement whose follow-up transaction fails once it holds the loaner-grants lock,
   * before it moves a mark or reconciles a member, as a failed settlement after an APPLY's commit
   * does; it is counted and logged like one.
   *
   * @param context the application context the settlement's other collaborators come from
   * @return the failing settlement
   */
  @NotNull
  public static P4kLoanerSettlement failing(@NotNull ApplicationContext context) {
    P4kConceptMarks failingMarks = mock(P4kConceptMarks.class);
    when(failingMarks.settlePending()).thenThrow(new IllegalStateException("settlement failed"));
    return new P4kLoanerSettlement(
        context.getBean(TransactionTemplate.class),
        context.getBean(LoanerGrantsLock.class),
        failingMarks,
        context.getBean(P4kPendingConceptMarkRepository.class),
        context.getBean(P4kImportRunRepository.class),
        context.getBean(AuditRecorder.class),
        context.getBean(P4kApplyMetrics.class));
  }
}
