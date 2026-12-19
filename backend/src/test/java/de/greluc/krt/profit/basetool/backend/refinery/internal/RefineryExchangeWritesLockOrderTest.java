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

package de.greluc.krt.profit.basetool.backend.refinery.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.inOrder;

import de.greluc.krt.profit.basetool.backend.orgunit.api.ProfitHierarchyService;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Pins the exchange refinery writer's lock order: the Profit hierarchy before an order's row
 * (REQ-PATCH-065).
 */
@ExtendWith(MockitoExtension.class)
class RefineryExchangeWritesLockOrderTest {

  private static final UUID OWNER = UUID.randomUUID();
  private static final UUID ORDER = UUID.randomUUID();

  @Mock private RefineryOrderRepository refineryOrderRepository;
  @Mock private ProfitHierarchyService profitHierarchy;
  @InjectMocks private RefineryExchangeWrites writes;

  @Test
  void lockingOneOwnOrderTakesTheProfitHierarchyFirst() {
    assertThat(writes.lockOwn(OWNER, ORDER)).isEmpty();

    InOrder order = inOrder(profitHierarchy, refineryOrderRepository);
    order.verify(profitHierarchy).lockForOrderWrite();
    order.verify(refineryOrderRepository).lockOwnedById(ORDER, OWNER);
  }

  @Test
  void lockingSeveralOwnOrdersTakesTheProfitHierarchyFirst() {
    assertThat(writes.lockOwn(OWNER, List.of(ORDER))).isEmpty();

    InOrder order = inOrder(profitHierarchy, refineryOrderRepository);
    order.verify(profitHierarchy).lockForOrderWrite();
    order.verify(refineryOrderRepository).lockOwnedByIdsOrderById(OWNER, List.of(ORDER));
  }
}
