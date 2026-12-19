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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.inOrder;

import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderRepository;
import de.greluc.krt.profit.basetool.backend.joborder.api.events.JobOrderMoneyMovedEvent;
import de.greluc.krt.profit.basetool.backend.joborder.api.events.JobOrderMoneyProvisionedEvent;
import de.greluc.krt.profit.basetool.backend.orgunit.api.ProfitHierarchyService;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Pins the money notice guard's lock order: the Profit hierarchy before the accounts and the order
 * (REQ-PATCH-065).
 */
@ExtendWith(MockitoExtension.class)
class JobOrderMoneyNoticeGuardTest {

  private static final UUID ORDER = UUID.randomUUID();
  private static final UUID HOLDER = UUID.randomUUID();
  private static final UUID RECIPIENT = UUID.randomUUID();
  private static final UUID ACTOR = UUID.randomUUID();

  @Mock private JobOrderRepository orders;
  @Mock private JobOrderMoneyHolderRepository holders;
  @Mock private JobOrderMoneyRecipients recipients;
  @Mock private JobOrderMoneyIdentityLock identityLock;
  @Mock private ProfitHierarchyService profitHierarchy;
  @InjectMocks private JobOrderMoneyNoticeGuard guard;

  @Test
  void aProvisionNoticeTakesTheProfitHierarchyBeforeTheAccountsAndTheOrder() {
    JobOrderMoneyProvisionedEvent event =
        new JobOrderMoneyProvisionedEvent(ORDER, HOLDER, RECIPIENT, ACTOR, false, 7);

    assertThat(guard.isCurrent(event)).isFalse();

    InOrder order = inOrder(profitHierarchy, identityLock, orders);
    order.verify(profitHierarchy).lockForOrderWrite();
    order.verify(identityLock).lockAccounts(RECIPIENT, ACTOR);
    order.verify(orders).lockForScopedEdit(ORDER);
  }

  @Test
  void aMovementNoticeTakesTheProfitHierarchyBeforeTheAccountsAndTheOrder() {
    UUID source = UUID.randomUUID();
    UUID destination = UUID.randomUUID();
    JobOrderMoneyMovedEvent event =
        new JobOrderMoneyMovedEvent(
            ORDER, HOLDER, null, RECIPIENT, ACTOR, source, destination, false, 7);

    assertThat(guard.isCurrent(event)).isFalse();

    InOrder order = inOrder(profitHierarchy, identityLock, orders);
    order.verify(profitHierarchy).lockForOrderWrite();
    order.verify(identityLock).lockAccounts(ACTOR, source, destination);
    order.verify(orders).lockForScopedEdit(ORDER);
  }
}
