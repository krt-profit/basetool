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

import java.util.Set;
import org.jetbrains.annotations.Unmodifiable;

/** Why the P4K import put a record on the review list (REQ-P4K-016). */
public enum P4kReviewReason {

  /**
   * An unmatched item or ship whose {@code playability} is {@code special}, {@code null} or
   * unknown, met while creating new rows (REQ-P4K-009).
   */
  UNCLEAR_PLAYABILITY,

  /**
   * A row an earlier seeding created that the current seeding rule of its kind would not create
   * (REQ-P4K-010).
   */
  SEEDED_NOT_CREATABLE,

  /**
   * A GUID that several rows would claim, or a row that several GUIDs would claim (REQ-P4K-007).
   */
  GUID_CONFLICT,

  /**
   * A manufacturer whose P4K name another row already holds; the import does not rename it
   * (REQ-P4K-020).
   */
  NAME_CONFLICT,

  /**
   * A personal-blueprint name key that no active blueprint's produced-item GUID resolves
   * (REQ-P4K-029); the case's GUID is a name-based UUID of the key.
   */
  PRODUCT_KEY_UNRESOLVED,

  /**
   * A personal-blueprint name key that resolves to several produced-item GUIDs (REQ-P4K-029); the
   * case's GUID is a name-based UUID of the key.
   */
  PRODUCT_KEY_AMBIGUOUS,

  /**
   * A UEX location row whose normalised name, type and linked parent match several starmap objects
   * (REQ-P4K-035); the case's GUID is a name-based UUID of the row.
   */
  STARMAP_LINK_AMBIGUOUS,

  /**
   * A UEX location row whose normalised name, type and linked parent match no starmap object
   * (REQ-P4K-035); the case's GUID is a name-based UUID of the row.
   */
  STARMAP_LINK_NOT_FOUND,

  /**
   * A city or space station with a storage place that a run would relink or unlink; the run leaves
   * the link (REQ-P4K-035); the case's GUID is a name-based UUID of the row.
   */
  STARMAP_LINK_PROTECTED,

  /**
   * A shop whose place holds several UEX terminals of the matching name (REQ-P4K-043); the case's
   * GUID is the shop's.
   */
  SHOP_LINK_AMBIGUOUS,

  /**
   * A shop whose place is unknown or holds no UEX terminal of the matching name (REQ-P4K-043); the
   * case's GUID is the shop's.
   */
  SHOP_LINK_NOT_FOUND,

  /**
   * A blueprint ingredient's {@code resourceGuid} or a {@code refinedSubtypeGuid} that no commodity
   * record carries as its {@code subtypeGuid} (REQ-P4K-024); the case's GUID is that {@code
   * ResourceType}.
   */
  RESOURCE_JOIN_NONE,

  /**
   * A blueprint ingredient's {@code resourceGuid} or a {@code refinedSubtypeGuid} that several
   * commodity records share as their {@code subtypeGuid}, so none is created or linked
   * (REQ-P4K-024, REQ-P4K-026); the case's GUID is that {@code ResourceType}.
   */
  RESOURCE_JOIN_SEVERAL,

  /**
   * A material without a resource group after the APPLY: the P4K matched no record, or its record
   * names no group (REQ-P4K-025); the case's GUID is a name-based UUID of the material.
   */
  NO_RESOURCE_GROUP,

  /**
   * A pledge-dataset entry several ship types match, or one whose row another entry reaches by name
   * only (REQ-P4K-087); the case's GUID derives from the entry's RSI ship id.
   */
  PLEDGE_AMBIGUOUS,

  /**
   * A pledge-dataset entry no row matches and none can be created for: its manufacturer code is
   * unknown or a ship type holds its name already (REQ-P4K-087); the case's GUID derives from the
   * entry's RSI ship id.
   */
  PLEDGE_NOT_CREATABLE,

  /**
   * A pledge-dataset entry whose row holds the P4K GUID of a playable ship, which is never marked
   * (REQ-P4K-087); the case's GUID derives from the entry's RSI ship id.
   */
  PLEDGE_PLAYABLE_SHIP,

  /**
   * A pledge-dataset entry whose row the P4K retired or an admin hid through a review case, which
   * is not marked (REQ-P4K-087); the case's GUID derives from the entry's RSI ship id.
   */
  PLEDGE_RETIRED_ROW,

  /**
   * A starmap object of an offered storage place that the game still has and at which it no longer
   * offers player storage (REQ-P4K-088); the case's GUID is the object's, and a hide hides the
   * place instead of the object.
   */
  STORAGE_REGISTRATION_GONE,

  /**
   * A starmap object of an offered storage place that left the game (REQ-P4K-088); the case's GUID
   * is the object's, and a hide hides the place instead of the object.
   */
  STORAGE_PLACE_OBJECT_GONE,

  /**
   * A correction whose raw value now equals its corrected value: the source fixed the value itself
   * (REQ-P4K-094); the case's GUID derives from the correction and the raw value.
   */
  CORRECTION_SOURCE_FIXED,

  /**
   * A curator's correction whose raw value differs from the one it was made or last kept against;
   * the correction still applies (REQ-P4K-094); the case's GUID derives from the correction and the
   * raw value.
   */
  CORRECTION_RAW_CHANGED,

  /**
   * A correction the run did not apply (REQ-P4K-092): its path or list index reaches nothing in the
   * record or no single stored entry, a value it feeds needs another one the catalogue cannot give,
   * or its list could not be stored with it. The correction may still be right; the case's GUID
   * derives from it.
   */
  CORRECTION_TARGET_MISSING,

  /**
   * An scmdb entry about a record of the export that maps onto no correctable value (REQ-P4K-098);
   * the case's GUID derives from the entry and the values it names. Resolved as keep only.
   */
  SCMDB_ENTRY_UNMAPPED,

  /**
   * A curator's correction that wins over an scmdb correction of another value on the same address
   * (REQ-P4K-098); the case's GUID derives from the curator's correction and the scmdb value. A
   * lift lifts the curator's correction, so the scmdb value applies.
   */
  SCMDB_CURATOR_DIFFERS,

  /**
   * A disabled scmdb address for which scmdb now names another value than when it was disabled
   * (REQ-P4K-099); the case's GUID derives from the disable and the new value. Resolved as keep
   * only.
   */
  SCMDB_DISABLED_CHANGED,

  /**
   * A faction reputation whose name matches several UEX factions (REQ-P4K-110); the case's GUID is
   * the faction reputation's.
   */
  FACTION_LINK_AMBIGUOUS,

  /**
   * A faction reputation whose name matches no UEX faction while a UEX faction is still unlinked
   * (REQ-P4K-110); the case's GUID is the faction reputation's.
   */
  FACTION_LINK_NOT_FOUND;

  /** The reasons of a correction's or an scmdb entry's case (REQ-P4K-094, REQ-P4K-098). */
  public static final @Unmodifiable Set<P4kReviewReason> CORRECTION_REASONS =
      Set.of(
          CORRECTION_SOURCE_FIXED,
          CORRECTION_RAW_CHANGED,
          CORRECTION_TARGET_MISSING,
          SCMDB_ENTRY_UNMAPPED,
          SCMDB_CURATOR_DIFFERS,
          SCMDB_DISABLED_CHANGED);

  /** The reasons of a case about a storage place's object (REQ-P4K-088). */
  private static final @Unmodifiable Set<P4kReviewReason> STORAGE_PLACE_REASONS =
      Set.of(STORAGE_REGISTRATION_GONE, STORAGE_PLACE_OBJECT_GONE);

  /** The correction reasons whose case a lift of its correction resolves. */
  private static final @Unmodifiable Set<P4kReviewReason> LIFTABLE =
      Set.of(
          CORRECTION_SOURCE_FIXED,
          CORRECTION_RAW_CHANGED,
          CORRECTION_TARGET_MISSING,
          SCMDB_CURATOR_DIFFERS);

  /**
   * Tells whether the reason is a correction's: such a case is resolved as keep or, where {@link
   * #isLiftable}, lift.
   *
   * @return {@code true} for a correction's reason
   */
  public boolean isCorrection() {
    return CORRECTION_REASONS.contains(this);
  }

  /**
   * Tells whether the reason is about a storage place: a hide of such a case hides the place and
   * leaves its object.
   *
   * @return {@code true} for a storage place's reason
   */
  public boolean isStoragePlace() {
    return STORAGE_PLACE_REASONS.contains(this);
  }

  /**
   * Tells whether a case of the reason may be resolved by lifting the correction it is about.
   *
   * @return {@code true} for a reason whose case names a curator's correction
   */
  public boolean isLiftable() {
    return LIFTABLE.contains(this);
  }
}
