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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import java.util.Collection;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * The two advisory lock levels of the loaners (REQ-HANGAR-036, ADR-0419), taken before any ship
 * row: the global loaner-grants lock in shared mode, which a catalogue trigger holds exclusively,
 * then the per-member loaner locks. A write that can change a member's loaners takes both at its
 * start and waits; an edit of a loaner's location, fitted mark or unit takes neither.
 *
 * <p>The member locks are taken in ascending key order. A key is the member's id hashed, so the
 * order is the same for every writer, whatever members it names, and no two writers deadlock.
 */
@Component
@RequiredArgsConstructor
class LoanerLocks {

  private final ShipTypeRepository shipTypes;
  private final LoanerRowRepository rows;

  /**
   * Takes the shared loaner-grants lock and the given members' loaner locks for the transaction,
   * waiting for a catalogue trigger and for another write of the same members.
   *
   * @param members the members whose loaners the write can change
   */
  void forMembers(@NotNull Collection<UUID> members) {
    shipTypes.shareLoanerGrants();
    members.stream().map(UUID::hashCode).distinct().sorted().forEach(rows::lockMemberLoaners);
  }
}
