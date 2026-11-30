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

import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The difference between the loaners some members hold and the loaners their ships grant
 * (REQ-HANGAR-036), as {@link LoanerPlanner} computes it: the reconciler applies it, the dry run
 * only counts it (REQ-HANGAR-037).
 *
 * @param added the loaners the members newly hold, by member and type
 * @param removed the loaner rows the members no longer hold, by row id
 */
record LoanerPlan(
    @NotNull @Unmodifiable List<NewLoaner> added,
    @NotNull @Unmodifiable List<EndedLoaner> removed) {

  /** The plan of members whose loaners already match their ships. */
  static final LoanerPlan NONE = new LoanerPlan(List.of(), List.of());

  /**
   * Copies the lists so the plan stays immutable.
   *
   * @param added the loaners the members newly hold
   * @param removed the loaner rows the members no longer hold
   */
  LoanerPlan {
    added = List.copyOf(added);
    removed = List.copyOf(removed);
  }

  /**
   * Whether the plan changes nothing.
   *
   * @return {@code true} when nothing is added or removed
   */
  boolean isEmpty() {
    return added.isEmpty() && removed.isEmpty();
  }

  /**
   * Lists the members the plan changes.
   *
   * @return their ids, each once, in ascending order
   */
  @NotNull
  Set<UUID> members() {
    Set<UUID> members = new TreeSet<>();
    added.forEach(loaner -> members.add(loaner.member()));
    removed.forEach(loaner -> members.add(loaner.member()));
    return members;
  }

  /**
   * A loaner a member newly holds.
   *
   * @param member the member
   * @param loanerTypeId the loaner type
   * @param sharedUnit the unit all its granting ships share, {@code null} for none; read only when
   *     {@code shared} holds
   * @param shared whether all its granting ships share one unit (or all have none)
   */
  record NewLoaner(
      @NotNull UUID member,
      @NotNull UUID loanerTypeId,
      @Nullable UUID sharedUnit,
      boolean shared) {}

  /**
   * A loaner row a member no longer holds.
   *
   * @param shipId the row
   * @param member the member
   * @param loanerTypeId the loaner type
   */
  record EndedLoaner(@NotNull UUID shipId, @NotNull UUID member, @NotNull UUID loanerTypeId) {}
}
