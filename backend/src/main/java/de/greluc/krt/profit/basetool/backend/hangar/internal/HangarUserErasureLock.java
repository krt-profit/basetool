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

import de.greluc.krt.profit.basetool.backend.platform.api.PreparedUserErasureParticipant;
import de.greluc.krt.profit.basetool.backend.platform.api.UserErasureLock;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Takes the shared loaner-grants lock and a departing member's loaner lock before the deletion
 * locks any row, as the account merge does (REQ-SEC-046, REQ-HANGAR-036). A hangar write of the
 * member that holds them and references the account never waits for the deletion while the deletion
 * waits for it. {@link HangarUserErasure} deletes the ships.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class HangarUserErasureLock extends UserErasureLock
    implements PreparedUserErasureParticipant {

  static final int POSITION = 3;

  private final LoanerLocks loanerLocks;

  /**
   * Places the locks in the deletion's order.
   *
   * @param loanerLocks the loaner locks
   */
  HangarUserErasureLock(@NotNull LoanerLocks loanerLocks) {
    super(POSITION);
    this.loanerLocks = loanerLocks;
  }

  @Override
  public void prepareErasure(@NotNull UUID userId) {
    loanerLocks.forMembers(List.of(userId));
  }
}
