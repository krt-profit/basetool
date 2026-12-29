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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrantTrigger;
import java.util.Locale;
import org.jetbrains.annotations.NotNull;

/**
 * What made the reconciler bring a member's loaners in line (REQ-HANGAR-036): the {@code trigger}
 * detail of {@code HANGAR_LOANERS_RECONCILED} and, in lower case, the bounded {@code trigger} label
 * of {@code basetool_loaner_changes_total}.
 */
enum LoanerTrigger {

  /**
   * A web write of the member's ships: „Meine Schiffe", the admin member hangar, „Hangar leeren".
   */
  SHIP_WRITE,

  /** The member's hangar import. */
  IMPORT,

  /** An Exchange ship change set. */
  EXCHANGE,

  /** The member's undo of a client's ship writes. */
  EXCHANGE_UNDO,

  /** An administrator's bulk undo of a client's ship writes. */
  EXCHANGE_BULK_UNDO,

  /** The P4K catalogue moved a ship type's concept mark. */
  CONCEPT_MARK,

  /** A loaner matrix revision came into force. */
  REVISION,

  /** An administrator's mapping of a loaner matrix text. */
  MAPPING,

  /** An administrator's concept-ship override. */
  OVERRIDE,

  /** An administrator's override of a loaner pair. */
  PAIR_OVERRIDE,

  /** The account erasure, which deletes the member's ships and loaners with them. */
  ERASURE,

  /** A merge of two ship types of one game ship (REQ-DATA-042). */
  SHIP_TYPE_MERGE,

  /** An administrator's merge of two accounts of one member (REQ-SEC-046). */
  ACCOUNT_MERGE,

  /** A patch change that wiped the member's in-game ships (REQ-PATCH-015). */
  PATCH_CHANGE,

  /** The daily repair run, which reconciles every member as a safety net. */
  REPAIR;

  /**
   * Returns the reconcile trigger a catalogue trigger is.
   *
   * @param trigger the catalogue trigger
   * @return the matching constant
   */
  static @NotNull LoanerTrigger of(@NotNull LoanerGrantTrigger trigger) {
    return switch (trigger) {
      case CONCEPT_MARK -> CONCEPT_MARK;
      case OVERRIDE -> OVERRIDE;
      case REVISION -> REVISION;
      case MAPPING -> MAPPING;
      case PAIR_OVERRIDE -> PAIR_OVERRIDE;
      case SHIP_TYPE_MERGE -> SHIP_TYPE_MERGE;
    };
  }

  /**
   * Whether a reconcile of this trigger sends {@code HANGAR_POSSIBLE_FORMER_LOANERS} to a member
   * who newly holds a loaner of a type they own import-locked ships of (REQ-HANGAR-043). The import
   * lists them in its own result dialog instead (REQ-HANGAR-015), the erasure and the patch wipe,
   * which only remove ships, add none, and the daily repair run changes nothing a member sees
   * beyond the repaired loaners.
   *
   * @return {@code false} for {@link #IMPORT}, {@link #ERASURE}, {@link #PATCH_CHANGE} and {@link
   *     #REPAIR}
   */
  boolean hintsFormerLoaners() {
    return switch (this) {
      case SHIP_WRITE,
          EXCHANGE,
          EXCHANGE_UNDO,
          EXCHANGE_BULK_UNDO,
          CONCEPT_MARK,
          REVISION,
          MAPPING,
          OVERRIDE,
          PAIR_OVERRIDE,
          SHIP_TYPE_MERGE,
          ACCOUNT_MERGE ->
          true;
      case IMPORT, ERASURE, PATCH_CHANGE, REPAIR -> false;
    };
  }

  /**
   * Whether the member hears of the loadouts an ended loaner takes along (REQ-LOADOUT-055).
   *
   * @return {@link LoadoutLossNotice#NEVER} for a write that acts for the member, for the member's
   *     undo, whose answer names the loadouts, and for the erasure; {@link
   *     LoadoutLossNotice#UNLESS_OWNER_ACTS} for a write in the browser, which an administrator may
   *     do for the member
   */
  @NotNull
  LoadoutLossNotice lossNotice() {
    return switch (this) {
      case SHIP_WRITE -> LoadoutLossNotice.UNLESS_OWNER_ACTS;
      case IMPORT, EXCHANGE, EXCHANGE_UNDO, ERASURE -> LoadoutLossNotice.NEVER;
      case EXCHANGE_BULK_UNDO,
          CONCEPT_MARK,
          REVISION,
          MAPPING,
          OVERRIDE,
          PAIR_OVERRIDE,
          SHIP_TYPE_MERGE,
          ACCOUNT_MERGE,
          PATCH_CHANGE,
          REPAIR ->
          LoadoutLossNotice.ALWAYS;
    };
  }

  /**
   * Returns the metric label of the trigger.
   *
   * @return the constant's name in lower case
   */
  @NotNull
  String tag() {
    return name().toLowerCase(Locale.ROOT);
  }
}
