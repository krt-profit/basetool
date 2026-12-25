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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

/** The type of one row of a P4K run's change report (REQ-P4K-014). */
public enum P4kChangeType {

  /** The run created a Basetool row for the GUID (REQ-P4K-009). */
  ADDED,

  /** A catalogue record without a Basetool row, with its identifiers (REQ-P4K-008). */
  UNMATCHED,

  /**
   * A catalogue record a stored row of its variant group or name already stands for, so it needs
   * neither a row nor a review case (REQ-P4K-050), or a blueprint repeating the one its covering
   * item has (REQ-P4K-028).
   */
  COVERED,

  /**
   * A second ship type of a record's ship, merged into the row holding the record (REQ-P4K-053).
   */
  MERGED,

  /**
   * A blueprint of a covered item whose recipe or craft time differs from the blueprints the
   * covering item has or could take (REQ-P4K-028); {@code field_name} is {@code output_item_id},
   * {@code old_value} names the item, {@code new_value} holds the keys of the differing blueprints.
   */
  BLUEPRINT_CONFLICT,

  /** A review case the run found (REQ-P4K-016); {@code field_name} holds its reason. */
  REVIEW,

  /**
   * A matched row whose SC Wiki UUID differs from the P4K GUID (REQ-P4K-007); {@code old_value}
   * holds the Wiki UUID, {@code new_value} the GUID.
   */
  IDENTITY_MISMATCH,

  /**
   * A value of a closed set the import does not know, read as {@code null} (REQ-P4K-003); {@code
   * field_name} names the field, {@code new_value} holds the value.
   */
  UNKNOWN_VALUE,

  /**
   * A field of a matched row the run wrote (REQ-P4K-014); {@code field_name} names the column,
   * {@code old_value} and {@code new_value} hold the values, both {@code null} for a game text.
   */
  CHANGED,

  /**
   * A P4K-known row the complete catalogue no longer lists, stamped by the sweep (REQ-P4K-011);
   * {@code still_live_elsewhere} flags a row UEX or the SC Wiki still list (REQ-P4K-013).
   */
  VANISHED,

  /** A stamped row the run matched again, its stamp cleared (REQ-P4K-011). */
  REAPPEARED,

  /**
   * A kind whose sweep did not run (REQ-P4K-011, REQ-P4K-012); {@code field_name} holds the {@link
   * P4kSweepOutcome}, {@code old_value} the kind's P4K-known rows and {@code new_value} the rows
   * the sweep would have stamped.
   */
  SWEEP_SKIPPED,

  /**
   * A ship loadout with issue codes or unresolved ports (REQ-P4K-040); {@code field_name} is {@code
   * loadout}, {@code old_value} holds the issue codes, {@code new_value} the unresolved ports.
   */
  LOADOUT_ISSUES,

  /**
   * A ship type whose concept-ship override contradicts the run's result (REQ-P4K-081); {@code
   * field_name} is {@code conceptOverride}, {@code old_value} holds the status the sources give the
   * type, {@code new_value} the override.
   */
  CONCEPT_OVERRIDE_CONTRADICTED,

  /**
   * A value of the export a live correction replaced before the reconcilers ran (REQ-P4K-092);
   * {@code field_name} holds the field path and list index, {@code old_value} the raw value and
   * {@code new_value} the corrected value, both {@code null} for a game text.
   */
  CORRECTED;

  /**
   * Tells whether a report row of this type stands for a Basetool row the run wrote: created,
   * merged, a field written, stamped by the sweep or its stamp cleared. The other types report what
   * the run found and write no row.
   *
   * @return {@code true} for a written row
   */
  public boolean writesRow() {
    return switch (this) {
      case ADDED, MERGED, CHANGED, VANISHED, REAPPEARED -> true;
      case UNMATCHED,
          COVERED,
          BLUEPRINT_CONFLICT,
          REVIEW,
          IDENTITY_MISMATCH,
          UNKNOWN_VALUE,
          SWEEP_SKIPPED,
          LOADOUT_ISSUES,
          CONCEPT_OVERRIDE_CONTRADICTED,
          CORRECTED ->
          false;
    };
  }
}
