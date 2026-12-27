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

package de.greluc.krt.profit.basetool.backend.operation.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.refinery.api.RefineryOrderFinanceReader;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.CannotAcquireLockException;

/** The payout locks an account merge takes before it locks the account rows. */
@ExtendWith(MockitoExtension.class)
class OperationUserReassignmentTest {

  private static final UUID FIRST = new UUID(0, 1);
  private static final UUID SECOND = new UUID(0, 2);
  private static final UUID THIRD = new UUID(0, 3);

  @Mock private OperationRepository operations;
  @Mock private OperationPayoutStatusRepository payoutMarks;
  @Mock private RefineryOrderFinanceReader refineryOrders;

  private final UUID source = UUID.randomUUID();
  private final UUID target = UUID.randomUUID();

  private OperationUserReassignment participant;

  @BeforeEach
  void participant() {
    participant =
        new OperationUserReassignment(
            operations, payoutMarks, new OperationPayoutStakes(operations, refineryOrders));
  }

  @Test
  void locksEveryOperationOfEitherAccountOnceInTheOrderOfTheirIds() {
    Set<UUID> refined = Set.of(UUID.randomUUID());
    when(operations.findIdsWithPayoutRowOf(source, source.toString()))
        .thenReturn(Set.of(THIRD, FIRST));
    when(operations.findIdsWithPayoutRowOf(target, target.toString())).thenReturn(Set.of(THIRD));
    when(refineryOrders.missionsWithCostsAdvancedBy(source)).thenReturn(Set.of());
    when(refineryOrders.missionsWithCostsAdvancedBy(target)).thenReturn(refined);
    when(operations.findIdsByMissionIds(Set.of())).thenReturn(Set.of());
    when(operations.findIdsByMissionIds(refined)).thenReturn(Set.of(SECOND));

    participant.prepareMerge(source, target);

    InOrder order = inOrder(operations);
    order.verify(operations).lockPayoutCalculation(FIRST);
    order.verify(operations).lockPayoutCalculation(SECOND);
    order.verify(operations).lockPayoutCalculation(THIRD);
  }

  @Test
  void locksAnOperationAnAccountJoinsWhileTheFirstOnesAreLocked() {
    when(operations.findIdsWithPayoutRowOf(source, source.toString()))
        .thenReturn(Set.of(SECOND), Set.of(SECOND, FIRST));

    participant.prepareMerge(source, target);

    InOrder order = inOrder(operations);
    order.verify(operations).lockPayoutCalculation(SECOND);
    order.verify(operations).lockPayoutCalculation(FIRST);
    verify(operations, times(2)).lockPayoutCalculation(any());
  }

  @Test
  void givesUpWhenEveryRoundFindsAnotherOperation() {
    when(operations.findIdsWithPayoutRowOf(source, source.toString()))
        .thenAnswer(_ -> Set.of(UUID.randomUUID()));

    assertThatThrownBy(() -> participant.prepareMerge(source, target))
        .isInstanceOf(CannotAcquireLockException.class);
  }

  @Test
  void anAccountWithoutPayoutMarksReportsNothing() {
    assertThat(participant.reassign(source, target)).isEmpty();
  }
}
