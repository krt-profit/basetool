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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrantOutcome;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What one reconcile changed on the members' loaners (REQ-HANGAR-036).
 *
 * @param byMember the change of each member it changed
 */
record LoanerReconcile(@NotNull @Unmodifiable Map<UUID, MemberChange> byMember) {

  /** The reconcile of members whose loaners already matched their ships. */
  static final LoanerReconcile NONE = new LoanerReconcile(Map.of());

  /**
   * Copies the map so the result stays immutable.
   *
   * @param byMember the change of each member it changed
   */
  LoanerReconcile {
    byMember = Map.copyOf(byMember);
  }

  /**
   * Sums the change up for the trigger's own audit event.
   *
   * @return the members changed, the loaners added and removed and the mission units released
   */
  @NotNull
  LoanerGrantOutcome outcome() {
    int added = byMember.values().stream().mapToInt(change -> change.added().size()).sum();
    int removed = byMember.values().stream().mapToInt(change -> change.removed().size()).sum();
    int detached = byMember.values().stream().mapToInt(MemberChange::detachedUnits).sum();
    return new LoanerGrantOutcome(byMember.size(), added, removed, detached);
  }

  /**
   * Lists the loaner types one member newly holds.
   *
   * @param member the member asked about
   * @return the types, none when the reconcile did not change the member
   */
  @NotNull
  @Unmodifiable
  Set<UUID> addedFor(@NotNull UUID member) {
    MemberChange change = byMember.get(member);
    return change == null ? Set.of() : change.added();
  }

  /**
   * What a reconcile changed on one member's loaners.
   *
   * @param added the loaner types the member newly holds
   * @param removed the loaner types the member stopped holding
   * @param detachedUnits how many mission units the removed loaners left
   */
  record MemberChange(
      @NotNull @Unmodifiable Set<UUID> added,
      @NotNull @Unmodifiable Set<UUID> removed,
      int detachedUnits) {

    /**
     * Copies the sets so the change stays immutable.
     *
     * @param added the loaner types the member newly holds
     * @param removed the loaner types the member stopped holding
     * @param detachedUnits how many mission units the removed loaners left
     */
    MemberChange {
      added = Set.copyOf(added);
      removed = Set.copyOf(removed);
    }
  }
}
