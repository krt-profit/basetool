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
import java.util.stream.Collectors;
import java.util.stream.Stream;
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
 * @param regranted the loaner rows the members keep whose granting types changed, by row id
 */
record LoanerPlan(
    @NotNull @Unmodifiable List<NewLoaner> added,
    @NotNull @Unmodifiable List<EndedLoaner> removed,
    @NotNull @Unmodifiable List<RegrantedLoaner> regranted) {

  /** The plan of members whose loaners already match their ships. */
  static final LoanerPlan NONE = new LoanerPlan(List.of(), List.of(), List.of());

  /**
   * Copies the lists so the plan stays immutable.
   *
   * @param added the loaners the members newly hold
   * @param removed the loaner rows the members no longer hold
   * @param regranted the kept loaner rows whose granting types changed
   */
  LoanerPlan {
    added = List.copyOf(added);
    removed = List.copyOf(removed);
    regranted = List.copyOf(regranted);
  }

  /**
   * Whether the plan adds and removes no loaner; it may still rewrite granting types.
   *
   * @return {@code true} when nothing is added or removed
   */
  boolean isEmpty() {
    return added.isEmpty() && removed.isEmpty();
  }

  /**
   * Lists the stored loaner rows the plan writes: those it removes and those it keeps with other
   * granting types.
   *
   * @return their ids, each once
   */
  @NotNull
  @Unmodifiable
  Set<UUID> writtenRows() {
    return Stream.concat(
            removed.stream().map(EndedLoaner::shipId),
            regranted.stream().map(RegrantedLoaner::shipId))
        .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * Lists the members whose loaners the plan adds or removes.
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
   * @param member the member who newly holds it
   * @param loanerTypeId the loaner type
   * @param sharedUnit the unit all its granting ships share, {@code null} for none; read only when
   *     {@code shared} holds
   * @param shared whether all its granting ships share one unit (or all have none)
   * @param grantingTypes the distinct types of the member's ships that grant it, in ascending order
   */
  record NewLoaner(
      @NotNull UUID member,
      @NotNull UUID loanerTypeId,
      @Nullable UUID sharedUnit,
      boolean shared,
      @NotNull @Unmodifiable List<UUID> grantingTypes) {

    /**
     * Copies the granting types so the loaner stays immutable.
     *
     * @param member the member who newly holds it
     * @param loanerTypeId the loaner type
     * @param sharedUnit the unit all its granting ships share, {@code null} for none
     * @param shared whether all its granting ships share one unit (or all have none)
     * @param grantingTypes the distinct granting types, in ascending order
     */
    NewLoaner {
      grantingTypes = List.copyOf(grantingTypes);
    }
  }

  /**
   * A loaner row a member no longer holds.
   *
   * @param shipId the row
   * @param member the member whose row it is
   * @param loanerTypeId the loaner type
   */
  record EndedLoaner(@NotNull UUID shipId, @NotNull UUID member, @NotNull UUID loanerTypeId) {}

  /**
   * A loaner row a member keeps whose granting types differ from the ones stored on it.
   *
   * @param shipId the row
   * @param member the member holding it
   * @param grantingTypes the distinct granting types now, in ascending order
   */
  record RegrantedLoaner(
      @NotNull UUID shipId, @NotNull UUID member, @NotNull @Unmodifiable List<UUID> grantingTypes) {

    /**
     * Copies the granting types so the loaner stays immutable.
     *
     * @param shipId the row
     * @param member the member holding it
     * @param grantingTypes the distinct granting types now, in ascending order
     */
    RegrantedLoaner {
      grantingTypes = List.copyOf(grantingTypes);
    }
  }
}
