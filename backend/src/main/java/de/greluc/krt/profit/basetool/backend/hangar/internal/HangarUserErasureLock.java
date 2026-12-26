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

import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.PreparedUserErasureParticipant;
import de.greluc.krt.profit.basetool.backend.platform.api.UserErasureLock;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Takes the shared loaner-grants lock, a departing member's loaner lock and then the member's ships
 * before the deletion locks any other row, as the account merge does (REQ-SEC-046, REQ-HANGAR-036).
 * A write that holds one of them and references the account never waits for the deletion while the
 * deletion waits for it. {@link HangarUserErasure} deletes the ships.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class HangarUserErasureLock extends UserErasureLock
    implements PreparedUserErasureParticipant {

  static final int POSITION = 3;

  private final LoanerLocks loanerLocks;
  private final ShipRepository ships;

  /**
   * Places the locks in the deletion's order.
   *
   * @param loanerLocks the loaner locks
   * @param ships the repository locking the ships
   */
  HangarUserErasureLock(@NotNull LoanerLocks loanerLocks, @NotNull ShipRepository ships) {
    super(POSITION);
    this.loanerLocks = loanerLocks;
    this.ships = ships;
  }

  @Override
  public void prepareErasure(@NotNull UUID userId) {
    loanerLocks.forMembers(List.of(userId));
    ships.lockIdsOwnedBy(List.of(userId));
  }
}
