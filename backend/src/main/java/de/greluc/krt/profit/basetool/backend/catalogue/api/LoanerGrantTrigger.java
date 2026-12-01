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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

/**
 * The catalogue trigger that may have changed which loaners the members' ships grant, as it hands
 * itself to every {@link LoanerGrantsObserver} (REQ-HANGAR-036).
 */
public enum LoanerGrantTrigger {

  /** A source moved a ship type's concept mark: the P4K import set or cleared its GUID. */
  CONCEPT_MARK,

  /** An administrator's concept-ship override moved a ship type's concept mark. */
  OVERRIDE,

  /** A loaner matrix revision came into force, automatically, past the threshold or rolled back. */
  REVISION,

  /** An administrator's mapping of a text changed how the applied revision reads. */
  MAPPING,

  /** An administrator set or cleared the override of a loaner pair (REQ-HANGAR-038). */
  PAIR_OVERRIDE,

  /**
   * Two ship types of one game ship merged (REQ-DATA-042): the merged type's ships, loaners,
   * mappings and pair overrides now name the survivor.
   */
  SHIP_TYPE_MERGE;

  /**
   * Whether the trigger moves the members' ships to another ship type, which the comparison of the
   * concept-ship grants before and after it cannot see (REQ-HANGAR-036, ADR-0421 amendment 3).
   *
   * @return {@code true} for {@link #SHIP_TYPE_MERGE}
   */
  public boolean retypesShips() {
    return switch (this) {
      case SHIP_TYPE_MERGE -> true;
      case CONCEPT_MARK, OVERRIDE, REVISION, MAPPING, PAIR_OVERRIDE -> false;
    };
  }
}
