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

import de.greluc.krt.profit.basetool.backend.platform.api.PreparedUserErasureParticipant;
import de.greluc.krt.profit.basetool.backend.platform.api.UserErasureLock;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Locks a departing member's part in the money of job orders before the deletion locks routes and
 * flights, as the account merge does (REQ-SEC-046). {@link JobOrderMemberUnlink} clears the
 * member's links in a later phase.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class JobOrderUserErasureLock extends UserErasureLock
    implements PreparedUserErasureParticipant {

  static final int POSITION = 7;

  private final JobOrderMoneyIdentityLock identityLock;

  /**
   * Places the locks in the deletion's order.
   *
   * @param identityLock the lock on an account in the money of job orders
   */
  JobOrderUserErasureLock(@NotNull JobOrderMoneyIdentityLock identityLock) {
    super(POSITION);
    this.identityLock = identityLock;
  }

  @Override
  public void prepareErasure(@NotNull UUID userId) {
    identityLock.lockAccounts(userId);
  }
}
