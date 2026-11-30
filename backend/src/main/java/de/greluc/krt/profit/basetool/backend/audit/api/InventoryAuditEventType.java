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

package de.greluc.krt.profit.basetool.backend.audit.api;

import org.jetbrains.annotations.NotNull;

/**
 * The audit event types of Lagerverwaltung, the squadron warehouse stock ({@link
 * AuditDomain#INVENTORY}, REQ-AUDIT-001); each is stored under its constant name.
 */
public enum InventoryAuditEventType implements AuditEventType {
  /** A warehouse row was linked to the surviving catalogue item or material. */
  INVENTORY_ITEM_CATALOGUE_REASSIGNED,
  /** A stock floor was linked or combined during catalogue reconciliation. */
  MIN_STOCK_LEVEL_CATALOGUE_REASSIGNED,
  /** A warehouse inventory row was created. */
  INVENTORY_ITEM_CREATED,
  /** A false original physical quantity and its connected retained stock facts were corrected. */
  INVENTORY_QUANTITY_CORRECTED,
  /** An explicitly selected connected stock portion's false current quality was corrected. */
  INVENTORY_QUALITY_CORRECTED,
  /**
   * A warehouse inventory row's associations / quality / amount were edited.
   *
   * @deprecated not emitted; retained so stored audit rows with this name stay readable
   */
  @Deprecated
  INVENTORY_ITEM_UPDATED,
  /**
   * Two or more matching warehouse rows were folded into one (stock merge): a {@code PIECE} write
   * merged automatically, or an {@code SCU} write opted in for that single action. The surviving
   * row absorbs the siblings' amounts and notes; offer-backed rows are never merged.
   */
  INVENTORY_ITEM_MERGED,
  /** A warehouse inventory row's free-text note was set or cleared. */
  INVENTORY_ITEM_NOTE_UPDATED,
  /**
   * A quantity slice earmarking part of a warehouse row to a job order or mission was added
   * (Variante C, REQ-INV-027). Independent of the entry-level create/update — an entry may hold
   * several such slices per dimension, each with its own amount.
   */
  INVENTORY_ALLOCATION_ADDED,
  /** An existing quantity slice's earmarked amount was changed (Variante C, REQ-INV-027). */
  INVENTORY_ALLOCATION_CHANGED,
  /**
   * A quantity slice was removed, releasing its amount back to the entry's unallocated remainder
   * (Variante C, REQ-INV-027).
   */
  INVENTORY_ALLOCATION_REMOVED,
  /** Stock was discarded/consumed (book-out type {@code DISCARD}); the row may be depleted. */
  INVENTORY_ITEM_CONSUMED,
  /** Stock was transferred to another owner/location (book-out type {@code TRANSFER}). */
  INVENTORY_ITEM_TRANSFERRED,
  /** Stock was sold, creating a mission finance entry (book-out type {@code SELL}). */
  INVENTORY_ITEM_SOLD,
  /**
   * Personal stock was rebooked into the shared squadron pool (Umbuchung): the source {@code
   * personal = true} row was split and the moved quantity inserted as a new {@code personal =
   * false} row stamped onto an org-unit pool.
   */
  INVENTORY_ITEM_DEPERSONALIZED,
  /**
   * Shared squadron stock was rebooked into the owner's personal pool (Umbuchung): the source
   * {@code personal = false} row was split and the moved quantity inserted as a new {@code personal
   * = true} row owned solely by that user.
   */
  INVENTORY_ITEM_PERSONALIZED,
  /** A material-collection row's delivered flag was toggled. */
  INVENTORY_ITEM_DELIVERY_TOGGLED,
  /** The caller bulk-checked-out several of their own inventory rows in one action. */
  INVENTORY_BULK_CHECKED_OUT,
  /**
   * The caller bulk-rebooked several of their own inventory rows in one action (Massen-Umbuchen,
   * REQ-INV-036) — moved them to another location/owner or flipped their personal marker. One
   * summarizing event per action carrying the mode and the moved/skipped counts, mirroring {@link
   * #INVENTORY_BULK_CHECKED_OUT}; the individual moves are not audited separately.
   */
  INVENTORY_BULK_REBOOKED,
  /** The admin emptied the whole (scoped) global warehouse — one summarizing event. */
  INVENTORY_WIPED,
  /**
   * A patch change wiped the stock rows created before its live time — one summary event per
   * trigger with the rows per wipe group and the members affected; the subject is the patch change
   * (REQ-PATCH-017).
   */
  INVENTORY_WIPED_BY_PATCH,
  /** A new inventory row was created from refinery output (cross-domain store). */
  INVENTORY_RECEIVED_FROM_REFINERY,
  /**
   * A new game-item stock row was booked in from a job-order production run (cross-domain store,
   * REQ-INV-032): the produced units land in the Lager at the location/owner/org-unit the operator
   * chose in the Herstellung modal, optionally auto-earmarked to the producing order.
   */
  INVENTORY_RECEIVED_FROM_PRODUCTION,
  /** Inventory stock was decremented/deleted by a job-order handover (cross-domain). */
  INVENTORY_HANDED_OVER,
  /** Inventory stock was decremented/deleted by a job-order production booking (cross-domain). */
  INVENTORY_CONSUMED_BY_PRODUCTION,
  /** A user's inventory rows were re-stamped onto/off an org unit on a membership change. */
  INVENTORY_ORG_RESTAMPED,
  /** A member changed the org unit of one of their own personal rows (REQ-INV-052). */
  INVENTORY_ORG_UNIT_CHANGED,
  /** A member changed the org unit of a selection of their own personal rows (REQ-INV-052). */
  INVENTORY_BULK_ORG_UNIT_CHANGED,
  /** A Logistician moved a shared row, or a part of it, into another pool (REQ-INV-059). */
  INVENTORY_POOL_CHANGED,
  /** A row, or a part split off it, was marked „gestohlen" (REQ-INV-053). */
  INVENTORY_STOLEN_MARKED,
  /** The „gestohlen" marker was removed from a row or a part split off it (REQ-INV-053). */
  INVENTORY_STOLEN_UNMARKED,
  /** A member set or removed the „gestohlen" marker on a selection of own rows (REQ-INV-053). */
  INVENTORY_BULK_STOLEN_CHANGED,
  /**
   * A shared row was set back by the undo of a connected application's org-stock writes: removed,
   * recreated or given back its earlier state (REQ-XCH-046).
   */
  INVENTORY_ITEM_RESTORED,
  /** A minimum stock level was set for a unit's pool (REQ-INV-068). */
  MIN_STOCK_LEVEL_SET,
  /** A minimum stock level's minimum, target or tier changed (REQ-INV-068). */
  MIN_STOCK_LEVEL_CHANGED,
  /** A minimum stock level was removed (REQ-INV-068). */
  MIN_STOCK_LEVEL_REMOVED,
  /** A minimum stock level was removed together with its deleted catalogue entry (REQ-INV-068). */
  MIN_STOCK_LEVEL_REMOVED_BY_CASCADE,
  /**
   * A deleted user's inventory rows were bulk-reassigned to the fallback admin.
   *
   * @deprecated not emitted, user deletion purges the rows instead ({@link
   *     #INVENTORY_PURGED_ON_USER_DELETION}); retained so stored audit rows stay readable
   */
  @Deprecated
  INVENTORY_OWNER_REASSIGNED,
  /**
   * A deleted user's warehouse rows and their allocations were purged with the account. Summary
   * event carrying the affected-row count; the deleted user is the target, the admin the actor.
   */
  INVENTORY_PURGED_ON_USER_DELETION,
  /** The inventory audit log was exported as a PDF or JSON for a period. */
  INVENTORY_AUDIT_EXPORTED,
  /** Inventory audit rows older than an admin-chosen cutoff were purged (retention). */
  INVENTORY_AUDIT_PURGED;

  /**
   * Returns {@link AuditDomain#INVENTORY}, the area every type of this enum belongs to.
   *
   * @return {@link AuditDomain#INVENTORY}
   */
  @Override
  public @NotNull AuditDomain domain() {
    return AuditDomain.INVENTORY;
  }
}
