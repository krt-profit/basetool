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

package de.greluc.krt.profit.basetool.backend.sharing.internal;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

/** A merge takes the locks of its two accounts in one order, whichever of them survives. */
class SharingAccountLocksTest {

  private static final UUID LOWER = new UUID(0, 1);
  private static final UUID HIGHER = new UUID(0, 2);

  private final SharingBanRepository bans = mock(SharingBanRepository.class);
  private final SharingAccountLocks locks = new SharingAccountLocks(bans);

  @Test
  void aMergeIntoTheHigherAccount_locksTheLowerFirst() {
    locks.prepareMerge(LOWER, HIGHER);

    verifyLowerFirst();
  }

  @Test
  void aMergeIntoTheLowerAccount_locksTheLowerFirstToo() {
    locks.prepareMerge(HIGHER, LOWER);

    verifyLowerFirst();
  }

  @Test
  void twoAccountsOfOneKey_takeOneLock() {
    locks.prepareMerge(LOWER, new UUID(1, 0));

    verify(bans).lockForBan(LOWER.hashCode());
    verifyNoMoreInteractions(bans);
  }

  private void verifyLowerFirst() {
    InOrder order = inOrder(bans);
    order.verify(bans).lockForBan(LOWER.hashCode());
    order.verify(bans).lockForBan(HIGHER.hashCode());
    verifyNoMoreInteractions(bans);
  }
}
