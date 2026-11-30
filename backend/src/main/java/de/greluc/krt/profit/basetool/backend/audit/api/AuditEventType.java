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

import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/**
 * Classifies an {@code AuditEvent} row (REQ-AUDIT-001). Each constant carries its {@link
 * AuditDomain}, so the persisted domain and type always agree; the set is not mirrored by a
 * database CHECK constraint.
 */
@RequiredArgsConstructor
public enum AuditEventType {

  /** A warehouse row was linked to the surviving catalogue item or material. */
  INVENTORY_ITEM_CATALOGUE_REASSIGNED(AuditDomain.INVENTORY),
  /** A stock floor was linked or combined during catalogue reconciliation. */
  MIN_STOCK_LEVEL_CATALOGUE_REASSIGNED(AuditDomain.INVENTORY),
  /** A job-order line was linked to the surviving catalogue item or material. */
  JOB_ORDER_ITEM_CATALOGUE_REASSIGNED(AuditDomain.JOB_ORDER),
  /** An owned, default or aliased blueprint was linked to the surviving catalogue item. */
  BLUEPRINT_CATALOGUE_REASSIGNED(AuditDomain.BLUEPRINT),
  /** A supply need or donation was linked to the surviving catalogue item or material. */
  SUPPLY_CATALOGUE_REASSIGNED(AuditDomain.SUPPLY),
  /** A purchasing deal was linked to the surviving catalogue item or material. */
  PURCHASING_CATALOGUE_REASSIGNED(AuditDomain.PURCHASING),
  /** A Materialbörse offer or request was linked to the surviving catalogue item or material. */
  MARKET_CATALOGUE_REASSIGNED(AuditDomain.MARKET),
  /** A hangar ship was linked to the ship type its own was merged into. */
  HANGAR_SHIP_CATALOGUE_REASSIGNED(AuditDomain.HANGAR),
  /** A mission or template unit was linked to the ship type its own was merged into. */
  MISSION_CATALOGUE_REASSIGNED(AuditDomain.MISSION),
  /** A warehouse inventory row was created. */
  INVENTORY_ITEM_CREATED(AuditDomain.INVENTORY),
  /** A false original physical quantity and its connected retained stock facts were corrected. */
  INVENTORY_QUANTITY_CORRECTED(AuditDomain.INVENTORY),
  /** An explicitly selected connected stock portion's false current quality was corrected. */
  INVENTORY_QUALITY_CORRECTED(AuditDomain.INVENTORY),
  /**
   * A warehouse inventory row's associations / quality / amount were edited.
   *
   * @deprecated not emitted; retained so stored audit rows with this name stay readable
   */
  @Deprecated
  INVENTORY_ITEM_UPDATED(AuditDomain.INVENTORY),
  /**
   * Two or more matching warehouse rows were folded into one (stock merge): a {@code PIECE} write
   * merged automatically, or an {@code SCU} write opted in for that single action. The surviving
   * row absorbs the siblings' amounts and notes; offer-backed rows are never merged.
   */
  INVENTORY_ITEM_MERGED(AuditDomain.INVENTORY),
  /** A warehouse inventory row's free-text note was set or cleared. */
  INVENTORY_ITEM_NOTE_UPDATED(AuditDomain.INVENTORY),
  /**
   * A quantity slice earmarking part of a warehouse row to a job order or mission was added
   * (Variante C, REQ-INV-027). Independent of the entry-level create/update — an entry may hold
   * several such slices per dimension, each with its own amount.
   */
  INVENTORY_ALLOCATION_ADDED(AuditDomain.INVENTORY),
  /** An existing quantity slice's earmarked amount was changed (Variante C, REQ-INV-027). */
  INVENTORY_ALLOCATION_CHANGED(AuditDomain.INVENTORY),
  /**
   * A quantity slice was removed, releasing its amount back to the entry's unallocated remainder
   * (Variante C, REQ-INV-027).
   */
  INVENTORY_ALLOCATION_REMOVED(AuditDomain.INVENTORY),
  /** Stock was discarded/consumed (book-out type {@code DISCARD}); the row may be depleted. */
  INVENTORY_ITEM_CONSUMED(AuditDomain.INVENTORY),
  /** Stock was transferred to another owner/location (book-out type {@code TRANSFER}). */
  INVENTORY_ITEM_TRANSFERRED(AuditDomain.INVENTORY),
  /** Stock was sold, creating a mission finance entry (book-out type {@code SELL}). */
  INVENTORY_ITEM_SOLD(AuditDomain.INVENTORY),
  /**
   * Personal stock was rebooked into the shared squadron pool (Umbuchung): the source {@code
   * personal = true} row was split and the moved quantity inserted as a new {@code personal =
   * false} row stamped onto an org-unit pool.
   */
  INVENTORY_ITEM_DEPERSONALIZED(AuditDomain.INVENTORY),
  /**
   * Shared squadron stock was rebooked into the owner's personal pool (Umbuchung): the source
   * {@code personal = false} row was split and the moved quantity inserted as a new {@code personal
   * = true} row owned solely by that user.
   */
  INVENTORY_ITEM_PERSONALIZED(AuditDomain.INVENTORY),
  /** A material-collection row's delivered flag was toggled. */
  INVENTORY_ITEM_DELIVERY_TOGGLED(AuditDomain.INVENTORY),
  /** The caller bulk-checked-out several of their own inventory rows in one action. */
  INVENTORY_BULK_CHECKED_OUT(AuditDomain.INVENTORY),
  /**
   * The caller bulk-rebooked several of their own inventory rows in one action (Massen-Umbuchen,
   * REQ-INV-036) — moved them to another location/owner or flipped their personal marker. One
   * summarizing event per action carrying the mode and the moved/skipped counts, mirroring {@link
   * #INVENTORY_BULK_CHECKED_OUT}; the individual moves are not audited separately.
   */
  INVENTORY_BULK_REBOOKED(AuditDomain.INVENTORY),
  /** The admin emptied the whole (scoped) global warehouse — one summarizing event. */
  INVENTORY_WIPED(AuditDomain.INVENTORY),
  /**
   * A patch change wiped the stock rows created before its live time — one summary event per
   * trigger with the rows per wipe group and the members affected; the subject is the patch change
   * (REQ-PATCH-017).
   */
  INVENTORY_WIPED_BY_PATCH(AuditDomain.INVENTORY),
  /** A new inventory row was created from refinery output (cross-domain store). */
  INVENTORY_RECEIVED_FROM_REFINERY(AuditDomain.INVENTORY),
  /**
   * A new game-item stock row was booked in from a job-order production run (cross-domain store,
   * REQ-INV-032): the produced units land in the Lager at the location/owner/org-unit the operator
   * chose in the Herstellung modal, optionally auto-earmarked to the producing order.
   */
  INVENTORY_RECEIVED_FROM_PRODUCTION(AuditDomain.INVENTORY),
  /** Inventory stock was decremented/deleted by a job-order handover (cross-domain). */
  INVENTORY_HANDED_OVER(AuditDomain.INVENTORY),
  /** Inventory stock was decremented/deleted by a job-order production booking (cross-domain). */
  INVENTORY_CONSUMED_BY_PRODUCTION(AuditDomain.INVENTORY),
  /** A user's inventory rows were re-stamped onto/off an org unit on a membership change. */
  INVENTORY_ORG_RESTAMPED(AuditDomain.INVENTORY),
  /** A member changed the org unit of one of their own personal rows (REQ-INV-052). */
  INVENTORY_ORG_UNIT_CHANGED(AuditDomain.INVENTORY),
  /** A member changed the org unit of a selection of their own personal rows (REQ-INV-052). */
  INVENTORY_BULK_ORG_UNIT_CHANGED(AuditDomain.INVENTORY),
  /** A Logistician moved a shared row, or a part of it, into another pool (REQ-INV-059). */
  INVENTORY_POOL_CHANGED(AuditDomain.INVENTORY),
  /** A row, or a part split off it, was marked „gestohlen" (REQ-INV-053). */
  INVENTORY_STOLEN_MARKED(AuditDomain.INVENTORY),
  /** The „gestohlen" marker was removed from a row or a part split off it (REQ-INV-053). */
  INVENTORY_STOLEN_UNMARKED(AuditDomain.INVENTORY),
  /** A member set or removed the „gestohlen" marker on a selection of own rows (REQ-INV-053). */
  INVENTORY_BULK_STOLEN_CHANGED(AuditDomain.INVENTORY),
  /**
   * A shared row was set back by the undo of a connected application's org-stock writes: removed,
   * recreated or given back its earlier state (REQ-XCH-046).
   */
  INVENTORY_ITEM_RESTORED(AuditDomain.INVENTORY),
  /** A minimum stock level was set for a unit's pool (REQ-INV-068). */
  MIN_STOCK_LEVEL_SET(AuditDomain.INVENTORY),
  /** A minimum stock level's minimum, target or tier changed (REQ-INV-068). */
  MIN_STOCK_LEVEL_CHANGED(AuditDomain.INVENTORY),
  /** A minimum stock level was removed (REQ-INV-068). */
  MIN_STOCK_LEVEL_REMOVED(AuditDomain.INVENTORY),
  /** A minimum stock level was removed together with its deleted catalogue entry (REQ-INV-068). */
  MIN_STOCK_LEVEL_REMOVED_BY_CASCADE(AuditDomain.INVENTORY),
  /**
   * A deleted user's inventory rows were bulk-reassigned to the fallback admin.
   *
   * @deprecated not emitted, user deletion purges the rows instead ({@link
   *     #INVENTORY_PURGED_ON_USER_DELETION}); retained so stored audit rows stay readable
   */
  @Deprecated
  INVENTORY_OWNER_REASSIGNED(AuditDomain.INVENTORY),
  /**
   * A deleted user's warehouse rows and their allocations were purged with the account. Summary
   * event carrying the affected-row count; the deleted user is the target, the admin the actor.
   */
  INVENTORY_PURGED_ON_USER_DELETION(AuditDomain.INVENTORY),
  /** The inventory audit log was exported as a PDF or JSON for a period. */
  INVENTORY_AUDIT_EXPORTED(AuditDomain.INVENTORY),
  /** Inventory audit rows older than an admin-chosen cutoff were purged (retention). */
  INVENTORY_AUDIT_PURGED(AuditDomain.INVENTORY),
  /** A material job order was created. */
  JOB_ORDER_CREATED(AuditDomain.JOB_ORDER),
  /** A member created an aUEC order through an exchange client (REQ-OXCH-004). */
  JOB_ORDER_CREATED_VIA_CLIENT(AuditDomain.JOB_ORDER),
  /** Actual aUEC reported as purpose-bound to one order. */
  JOB_ORDER_MONEY_PROVIDED(AuditDomain.JOB_ORDER),
  JOB_ORDER_MONEY_MOVED(AuditDomain.JOB_ORDER),
  /** The authoritative Bank decision changed a linked order attempt. */
  JOB_ORDER_MONEY_BANK_DECIDED(AuditDomain.JOB_ORDER),
  JOB_ORDER_MONEY_CORRECTED(AuditDomain.JOB_ORDER),
  JOB_ORDER_MONEY_REASSIGNED(AuditDomain.JOB_ORDER),
  JOB_ORDER_MONEY_HOLDER_IDENTITY_CHANGED(AuditDomain.JOB_ORDER),
  JOB_ORDER_MONEY_RECIPIENT_CHANGED(AuditDomain.JOB_ORDER),
  JOB_ORDER_MONEY_TARGET_CHANGED(AuditDomain.JOB_ORDER),
  /** A member changed an aUEC order's target through an exchange client (REQ-OXCH-007). */
  JOB_ORDER_TARGET_CHANGED_VIA_CLIENT(AuditDomain.JOB_ORDER),
  /** A unit's outstanding aUEC commitment changed. */
  JOB_ORDER_MONEY_COMMITMENT_CHANGED(AuditDomain.JOB_ORDER),
  /**
   * A patch change's currency wipe booked the aUEC shortages, cancelled the waiting Bank attempts
   * and ended the commitments: one summary event per trigger with the counts, whose subject is the
   * patch change (REQ-PATCH-046).
   */
  JOB_ORDER_MONEY_CURRENCY_WIPED(AuditDomain.JOB_ORDER),
  /** An item job order was created. */
  JOB_ORDER_ITEM_CREATED(AuditDomain.JOB_ORDER),
  /** A material job order was edited (materials/handle/requesting unit). */
  JOB_ORDER_UPDATED(AuditDomain.JOB_ORDER),
  /**
   * A member changed an aUEC order's comment through an exchange client; the text is never recorded
   * (REQ-OXCH-008).
   */
  JOB_ORDER_COMMENT_CHANGED_VIA_CLIENT(AuditDomain.JOB_ORDER),
  /** An item job order was edited (item lines rebuilt). */
  JOB_ORDER_ITEM_UPDATED(AuditDomain.JOB_ORDER),
  /** A job order's status was changed via the status endpoint. */
  JOB_ORDER_STATUS_CHANGED(AuditDomain.JOB_ORDER),
  /** A member cancelled an aUEC order through an exchange client (REQ-OXCH-006). */
  JOB_ORDER_CANCELLED_VIA_CLIENT(AuditDomain.JOB_ORDER),
  /** A job order was moved to a new priority slot. */
  JOB_ORDER_PRIORITY_CHANGED(AuditDomain.JOB_ORDER),
  /**
   * An item order's blueprint-coverage variant-counting mode was toggled (with/without variants).
   */
  JOB_ORDER_BLUEPRINT_COUNTING_CHANGED(AuditDomain.JOB_ORDER),
  /** A job order was hard-deleted (label snapshotted into details before deletion). */
  JOB_ORDER_DELETED(AuditDomain.JOB_ORDER),
  /** A job order reached COMPLETED — the single funnel for manual and auto-completion. */
  JOB_ORDER_COMPLETED(AuditDomain.JOB_ORDER),
  /** A job order's responsible (processing) org unit was reassigned. */
  JOB_ORDER_REASSIGNED(AuditDomain.JOB_ORDER),
  /** A user was added as a job-order assignee. */
  JOB_ORDER_ASSIGNEE_ADDED(AuditDomain.JOB_ORDER),
  /** A user was removed as a job-order assignee. */
  JOB_ORDER_ASSIGNEE_REMOVED(AuditDomain.JOB_ORDER),
  /** An assignee's free-text note was set (note body never stored — length only). */
  JOB_ORDER_ASSIGNEE_NOTE_SET(AuditDomain.JOB_ORDER),
  /** An assignee's free-text note was cleared. */
  JOB_ORDER_ASSIGNEE_NOTE_CLEARED(AuditDomain.JOB_ORDER),
  /**
   * A user who is not a direct member of the order's processing unit was added as an assignee,
   * which grants them read visibility of the order (REQ-ORDERS-047).
   */
  JOB_ORDER_EXTERNAL_ASSIGNEE_ADDED(AuditDomain.JOB_ORDER),
  /**
   * A user who is not a direct member of the order's processing unit was removed as an assignee,
   * ending the read visibility the entry granted (REQ-ORDERS-047).
   */
  JOB_ORDER_EXTERNAL_ASSIGNEE_REMOVED(AuditDomain.JOB_ORDER),
  /** A material requirement bucket was unlinked from a job order. */
  JOB_ORDER_MATERIAL_UNLINKED(AuditDomain.JOB_ORDER),
  /** A single inventory row was detached from a job order. */
  JOB_ORDER_INVENTORY_UNLINKED(AuditDomain.JOB_ORDER),
  /**
   * A patch change wiped stock earmarked for job orders — one summary event per trigger with the
   * number of orders affected; the subject is the patch change (REQ-PATCH-017).
   */
  JOB_ORDERS_STOCK_WIPED_BY_PATCH(AuditDomain.JOB_ORDER),
  /** A material handover was recorded against a job order. */
  JOB_ORDER_HANDOVER_CREATED(AuditDomain.JOB_ORDER),
  /** An item handover was recorded against a job order. */
  JOB_ORDER_ITEM_HANDOVER_CREATED(AuditDomain.JOB_ORDER),
  /** A production booking was recorded against an item order (units manufactured). */
  JOB_ORDER_PRODUCTION_BOOKED(AuditDomain.JOB_ORDER),
  /** A squadron claim on a job order was created or updated (upsert). */
  JOB_ORDER_CLAIM_UPSERTED(AuditDomain.JOB_ORDER),
  /** A squadron claim was withdrawn. */
  JOB_ORDER_CLAIM_WITHDRAWN(AuditDomain.JOB_ORDER),
  /** A Staffel began active support for a job order. */
  JOB_ORDER_PARTICIPATION_ENROLLED(AuditDomain.JOB_ORDER),
  /** An active supporting participation ended. */
  JOB_ORDER_PARTICIPATION_ENDED(AuditDomain.JOB_ORDER),
  /** A quality tier was added to the catalogue (REQ-ORDERS-036). */
  QUALITY_TIER_CREATED(AuditDomain.JOB_ORDER),
  /** A quality tier's code, labels, order or floor was changed. */
  QUALITY_TIER_UPDATED(AuditDomain.JOB_ORDER),
  /** A quality tier was withdrawn from the pickers; existing references keep it. */
  QUALITY_TIER_DEACTIVATED(AuditDomain.JOB_ORDER),
  /** An unreferenced quality tier was deleted. */
  QUALITY_TIER_DELETED(AuditDomain.JOB_ORDER),
  /** The job-order audit log was exported as a PDF or JSON for a period. */
  JOB_ORDER_AUDIT_EXPORTED(AuditDomain.JOB_ORDER),
  /** Job-order audit rows older than an admin-chosen cutoff were purged (retention). */
  JOB_ORDER_AUDIT_PURGED(AuditDomain.JOB_ORDER),
  /** A refinery order was created. */
  REFINERY_ORDER_CREATED(AuditDomain.REFINERY),
  /** A refinery order was edited (incl. status moves folded into details). */
  REFINERY_ORDER_UPDATED(AuditDomain.REFINERY),
  /** A refinery order was cancelled (soft-delete to status CANCELED). */
  REFINERY_ORDER_CANCELED(AuditDomain.REFINERY),
  /** A refinery order was removed with its goods (REQ-XCH-055, REQ-XCH-056). */
  REFINERY_ORDER_DELETED(AuditDomain.REFINERY),
  /** The undo of a client's delete recreated a refinery order under its ids (REQ-XCH-056). */
  REFINERY_ORDER_RESTORED(AuditDomain.REFINERY),
  /** A refinery order was completed, storing its yields to inventory. */
  REFINERY_ORDER_STORED(AuditDomain.REFINERY),
  /** An admin created a refining-method reference row. */
  REFINERY_METHOD_CREATED(AuditDomain.REFINERY),
  /** An admin edited a refining-method reference row (name/description). */
  REFINERY_METHOD_UPDATED(AuditDomain.REFINERY),
  /** An admin deleted a refining-method reference row. */
  REFINERY_METHOD_DELETED(AuditDomain.REFINERY),
  /** The scheduled UEX refining-method sync ran — one summarizing event per run. */
  REFINERY_METHODS_SYNCED(AuditDomain.REFINERY),
  /** The scheduled UEX refinery-yield sync ran — one summarizing event per run. */
  REFINERY_YIELDS_SYNCED(AuditDomain.REFINERY),
  /** A deleted user's refinery orders were bulk-reassigned to the fallback admin. */
  REFINERY_ORDERS_REASSIGNED(AuditDomain.REFINERY),
  /** A refinery good was linked to the material its own was merged into (REQ-DATA-046). */
  REFINERY_CATALOGUE_REASSIGNED(AuditDomain.REFINERY),
  /**
   * A patch change cancelled the running refinery orders started before its live time — one summary
   * event per trigger with the count; the subject is the patch change (REQ-PATCH-006).
   */
  REFINERY_ORDERS_CANCELED_BY_PATCH(AuditDomain.REFINERY),
  /** The refinery audit log was exported as a PDF or JSON for a period. */
  REFINERY_AUDIT_EXPORTED(AuditDomain.REFINERY),
  /** Refinery audit rows older than an admin-chosen cutoff were purged (retention). */
  REFINERY_AUDIT_PURGED(AuditDomain.REFINERY),
  /** A personal inventory item was created (admin-on-behalf sets the target user). */
  PERSONAL_INVENTORY_CREATED(AuditDomain.PERSONAL_INVENTORY),
  /** A personal inventory item was updated. */
  PERSONAL_INVENTORY_UPDATED(AuditDomain.PERSONAL_INVENTORY),
  /** A personal inventory item was deleted. */
  PERSONAL_INVENTORY_DELETED(AuditDomain.PERSONAL_INVENTORY),
  /**
   * A deleted user's "Mein Inventar" and personal blueprints were purged with the account
   * (REQ-DATA-008). Summary event carrying the two affected-row counts.
   */
  PERSONAL_DATA_PURGED_ON_USER_DELETION(AuditDomain.PERSONAL_INVENTORY),
  /** The personal-inventory audit log was exported as a PDF or JSON for a period. */
  PERSONAL_INVENTORY_AUDIT_EXPORTED(AuditDomain.PERSONAL_INVENTORY),
  /** Personal-inventory audit rows older than an admin-chosen cutoff were purged (retention). */
  PERSONAL_INVENTORY_AUDIT_PURGED(AuditDomain.PERSONAL_INVENTORY),
  /** A mission (or sub-mission) was created. */
  MISSION_CREATED(AuditDomain.MISSION),
  /** A mission's core / schedule / flags metadata was edited (details name the section). */
  MISSION_UPDATED(AuditDomain.MISSION),
  /** A mission was hard-deleted (its inventory/refinery links are detached, not deleted). */
  MISSION_DELETED(AuditDomain.MISSION),
  /** An org unit's mission template was created. */
  MISSION_TEMPLATE_CREATED(AuditDomain.MISSION),
  /** An org unit's mission template was edited. */
  MISSION_TEMPLATE_UPDATED(AuditDomain.MISSION),
  /** An org unit's mission template was deleted. */
  MISSION_TEMPLATE_DELETED(AuditDomain.MISSION),
  /** A participant (registered user or guest) joined or was added to a mission. */
  MISSION_PARTICIPANT_ADDED(AuditDomain.MISSION),
  /** A participant was removed from a mission. */
  MISSION_PARTICIPANT_REMOVED(AuditDomain.MISSION),
  /** A participant's attributes (job type, times, org units, payout preference) were edited. */
  MISSION_PARTICIPANT_UPDATED(AuditDomain.MISSION),
  /** A participant was checked in (start time stamped). */
  MISSION_PARTICIPANT_CHECKED_IN(AuditDomain.MISSION),
  /** A participant was checked out (end time stamped). */
  MISSION_PARTICIPANT_CHECKED_OUT(AuditDomain.MISSION),
  /** A unit (ship/team) was added to a mission. */
  MISSION_UNIT_ADDED(AuditDomain.MISSION),
  /** A mission unit was edited. */
  MISSION_UNIT_UPDATED(AuditDomain.MISSION),
  /** A mission unit was removed. */
  MISSION_UNIT_REMOVED(AuditDomain.MISSION),
  /** A participant was assigned as crew to a mission unit. */
  MISSION_CREW_ADDED(AuditDomain.MISSION),
  /** A crew assignment's roles were edited. */
  MISSION_CREW_UPDATED(AuditDomain.MISSION),
  /** A crew assignment was removed from a mission unit. */
  MISSION_CREW_REMOVED(AuditDomain.MISSION),
  /** A mission radio frequency was created or updated. */
  MISSION_FREQUENCY_CHANGED(AuditDomain.MISSION),
  /** A mission radio frequency was removed. */
  MISSION_FREQUENCY_REMOVED(AuditDomain.MISSION),
  /** A mission's owner was changed. */
  MISSION_OWNER_CHANGED(AuditDomain.MISSION),
  /** A mission's owning org unit (Staffel/SK/Bereich/OL, or ownerless) was reassigned. */
  MISSION_OWNING_ORG_UNIT_CHANGED(AuditDomain.MISSION),
  /** A mission's party lead (Veranstaltungsleiter) was set or cleared. */
  MISSION_PARTY_LEAD_CHANGED(AuditDomain.MISSION),
  /** A co-manager was added to a mission. */
  MISSION_MANAGER_ADDED(AuditDomain.MISSION),
  /** A co-manager was removed from a mission. */
  MISSION_MANAGER_REMOVED(AuditDomain.MISSION),
  /** A mission finance entry (income/expense) was created. */
  MISSION_FINANCE_ENTRY_CREATED(AuditDomain.MISSION),
  /** A mission finance entry was edited. */
  MISSION_FINANCE_ENTRY_UPDATED(AuditDomain.MISSION),
  /** A mission finance entry was deleted. */
  MISSION_FINANCE_ENTRY_DELETED(AuditDomain.MISSION),
  /** An Ablauf (procedure) step was added to a mission. */
  MISSION_STEP_ADDED(AuditDomain.MISSION),
  /** An Ablauf step's title or time/place hint was edited. */
  MISSION_STEP_UPDATED(AuditDomain.MISSION),
  /** An Ablauf step was removed from a mission. */
  MISSION_STEP_REMOVED(AuditDomain.MISSION),
  /** A mission's Ablauf steps were reordered (one event per reorder action). */
  MISSION_STEP_REORDERED(AuditDomain.MISSION),
  /** An Ablauf step's shared done flag was toggled on or off. */
  MISSION_STEP_DONE_CHANGED(AuditDomain.MISSION),
  /** A goal (Ziel) was added to a mission. */
  MISSION_OBJECTIVE_ADDED(AuditDomain.MISSION),
  /** A mission goal's text or classification was edited. */
  MISSION_OBJECTIVE_UPDATED(AuditDomain.MISSION),
  /** A goal was removed from a mission. */
  MISSION_OBJECTIVE_REMOVED(AuditDomain.MISSION),
  /** A mission's goals were reordered (one event per reorder action). */
  MISSION_OBJECTIVE_REORDERED(AuditDomain.MISSION),
  /** The mission audit log was exported as a PDF or JSON for a period. */
  MISSION_AUDIT_EXPORTED(AuditDomain.MISSION),
  /** Mission audit rows older than an admin-chosen cutoff were purged (retention). */
  MISSION_AUDIT_PURGED(AuditDomain.MISSION),
  /** An operation was created. */
  OPERATION_CREATED(AuditDomain.OPERATION),
  /** An operation was edited (name / description / status; details name a status change). */
  OPERATION_UPDATED(AuditDomain.OPERATION),
  /** An operation was hard-deleted (its missions are unlinked, not deleted). */
  OPERATION_DELETED(AuditDomain.OPERATION),
  /** A participant's payout status on an operation was toggled paid / unpaid. */
  OPERATION_PAYOUT_TOGGLED(AuditDomain.OPERATION),
  /** The operation audit log was exported as a PDF or JSON for a period. */
  OPERATION_AUDIT_EXPORTED(AuditDomain.OPERATION),
  /** Operation audit rows older than an admin-chosen cutoff were purged (retention). */
  OPERATION_AUDIT_PURGED(AuditDomain.OPERATION),
  /** A user was added as a member of an org unit (Staffel / Spezialkommando). */
  MEMBERSHIP_GRANTED(AuditDomain.ROLE),
  /** A user's membership of an org unit was removed (incl. a Staffel move's old row). */
  MEMBERSHIP_REVOKED(AuditDomain.ROLE),
  /** A leadership rank was assigned to a membership that previously held none. */
  ROLE_GRANTED(AuditDomain.ROLE),
  /** A membership's existing leadership rank was changed to a different rank. */
  ROLE_CHANGED(AuditDomain.ROLE),
  /** A membership's leadership rank was revoked (back to a plain member, or the row deleted). */
  ROLE_REVOKED(AuditDomain.ROLE),
  /** The Logistician / Mission-Manager capability flags on a membership were changed. */
  CAPABILITY_FLAGS_CHANGED(AuditDomain.ROLE),
  /**
   * An admin replaced the permission set of a role in the local role catalog (REQ-AUDIT-001). The
   * subject is the role's {@code code}; the details carry the added and removed permission names.
   */
  ROLE_PERMISSIONS_CHANGED(AuditDomain.ROLE),
  /** A role description was edited; details contain only its new section version. */
  ROLE_DESCRIPTION_CHANGED(AuditDomain.ROLE),
  /**
   * An admin changed a member's numeric member rank (1–20). The subject and the target are the
   * member; the details carry only the {@code from} and {@code to} ranks.
   */
  MEMBER_RANK_CHANGED(AuditDomain.ROLE),
  /**
   * One of the four application roles was assigned to a member in the Basetool (REQ-SEC-088). The
   * subject and the target are the member; the details carry the {@code role} code and, for the
   * login-time grant, {@code source=bootstrap}.
   */
  USER_ROLE_ASSIGNED(AuditDomain.ROLE),
  /**
   * One of the four application roles was withdrawn from a member in the Basetool (REQ-SEC-088).
   * The subject and the target are the member; the details carry the {@code role} code.
   */
  USER_ROLE_WITHDRAWN(AuditDomain.ROLE),
  /** A Kommandogruppe was created within a squadron. */
  KOMMANDO_GROUP_CREATED(AuditDomain.ROLE),
  /** A Kommandogruppe was renamed or reordered. */
  KOMMANDO_GROUP_UPDATED(AuditDomain.ROLE),
  /** A Kommandogruppe was deleted (its squadron-rank member links are cleared first). */
  KOMMANDO_GROUP_DELETED(AuditDomain.ROLE),
  /** An org unit (Staffel, SK, Bereich or Organisationsleitung) was created. */
  ORG_UNIT_CREATED(AuditDomain.ROLE),
  /** An org unit's name, shorthand or description changed; the details name the fields. */
  ORG_UNIT_UPDATED(AuditDomain.ROLE),
  /** An org unit was soft-deleted. */
  ORG_UNIT_DEACTIVATED(AuditDomain.ROLE),
  /** A soft-deleted org unit was reactivated. */
  ORG_UNIT_REACTIVATED(AuditDomain.ROLE),
  /** An org unit's Job-Order processor eligibility flag was flipped. */
  ORG_UNIT_PROFIT_ELIGIBILITY_CHANGED(AuditDomain.ROLE),
  /** An org unit's parent edge in the hierarchy was set, moved or cleared. */
  ORG_UNIT_PARENT_CHANGED(AuditDomain.ROLE),
  /**
   * An admin hard-deleted a user account (REQ-DATA-008). Marker event naming the removed account
   * and summarising what went with it, so the per-area purge events can be correlated to one
   * deletion.
   */
  USER_DELETED(AuditDomain.ROLE),
  /**
   * An admin merged two accounts of one member, moving everything the source owned onto the target
   * (REQ-SEC-045, ADR-0142). The payload carries both account ids and per-table row counts, never
   * the callsign; rows attributing past acts stay on the source.
   */
  USER_MERGED(AuditDomain.ROLE),
  /**
   * A member raised an Art. 17 erasure request on their own profile (REQ-SEC-061). The details
   * carry only the {@code eraseHistoryRequested} flag.
   */
  ACCOUNT_DELETION_REQUESTED(AuditDomain.ROLE),
  /** A member withdrew their own pending erasure request before it was decided (REQ-SEC-061). */
  ACCOUNT_DELETION_REQUEST_WITHDRAWN(AuditDomain.ROLE),
  /**
   * An admin refused a member's erasure request (REQ-SEC-061). The reasoning is recorded on the
   * request row, where Art. 12(4) obliges the controller to be able to tell the requester why —
   * <b>not</b> in the details payload, which carries no user free text (REQ-AUDIT-001).
   */
  ACCOUNT_DELETION_REQUEST_DECLINED(AuditDomain.ROLE),
  /**
   * An admin carried out a member's erasure request (REQ-SEC-061). Written before the delete in the
   * same transaction; the payload carries the request id plus the requested and granted flags.
   */
  ACCOUNT_DELETION_REQUEST_EXECUTED(AuditDomain.ROLE),
  /**
   * An erasure's local half committed but the Keycloak account could not be deleted (REQ-SEC-061).
   *
   * <p>Written in its own transaction after the commit, with {@code target_user_id} {@code null}
   * and the deleted account's id in {@code subject_id}. The payload carries the request id and the
   * exception's class name, never its message.
   */
  ACCOUNT_DELETION_KEYCLOAK_DELETE_FAILED(AuditDomain.ROLE),
  /**
   * An admin anonymised a member's surviving handle snapshots across the audit trails, bank
   * history, booking requests and handover recipients (REQ-SEC-062). Written after the update; the
   * details carry per-column row counts, never the removed handle.
   */
  HANDLE_SNAPSHOTS_ANONYMISED(AuditDomain.ROLE),
  /**
   * The daily name retention removed names and free texts past three years (REQ-DATA-047). Written
   * only when a row changed; the details carry the cutoff and per-area row counts, never a text.
   */
  NAME_RETENTION_APPLIED(AuditDomain.ROLE),
  /**
   * The erasure register's daily pass deleted an account row or a Keycloak user of a deleted
   * account again, or let register entries expire (REQ-DATA-048); written only when something
   * changed, the details carry counts and the cutoff, never an id.
   */
  ERASURE_REGISTER_APPLIED(AuditDomain.ROLE),
  /**
   * An admin ran the Personensuche for a name (REQ-SEC-060); the one read recorded in this trail.
   * The payload carries the term's length, the hit count and whether the result was capped, never
   * the term itself.
   */
  PERSON_SEARCH_PERFORMED(AuditDomain.ROLE),
  /**
   * A member exported their own data under Art. 15 / Art. 20, or an admin exported another
   * account's (REQ-SEC-058). Recorded because a data export is a read of everything the system
   * holds about a person and the one operation whose misuse would otherwise leave no trace; the
   * details payload carries the format and the section count, never the content.
   */
  PERSONAL_DATA_EXPORTED(AuditDomain.ROLE),
  /** The role &amp; membership audit log was exported as a PDF or JSON for a period. */
  ROLE_AUDIT_EXPORTED(AuditDomain.ROLE),
  /** Role &amp; membership audit rows older than an admin-chosen cutoff were purged (retention). */
  ROLE_AUDIT_PURGED(AuditDomain.ROLE),
  /** A Lager row was released to the Materialbörse (an offer became publicly listed). */
  MARKET_OFFER_RELEASED(AuditDomain.MARKET),
  /** An offer was taken off the board (deactivated) by its owner. */
  MARKET_OFFER_DEACTIVATED(AuditDomain.MARKET),
  /** A stock book-out lowered an offer's offered amount or item quantity to what the row holds. */
  MARKET_OFFER_REDUCED(AuditDomain.MARKET),
  /** A stock book-out emptied the row an offer stood on, and the offer went with it. */
  MARKET_OFFER_REMOVED(AuditDomain.MARKET),
  /**
   * A patch change wiped the stock the active offers stood on, and the offers ended — one summary
   * event per trigger with the count; the subject is the patch change (REQ-PATCH-017).
   */
  MARKET_OFFERS_ENDED_BY_PATCH(AuditDomain.MARKET),
  /** An offer's trade remark was edited by its owner. */
  MARKET_REMARK_UPDATED(AuditDomain.MARKET),
  /** A member registered interest in an offer ("Interesse anmelden"). */
  MARKET_INTEREST_REGISTERED(AuditDomain.MARKET),
  /** A member withdrew their interest from an offer ("Interesse zurückziehen"). */
  MARKET_INTEREST_WITHDRAWN(AuditDomain.MARKET),
  /**
   * A wanted-listing (Gesuch) was posted to the Materialbörse (a request became publicly listed).
   */
  MARKET_REQUEST_CREATED(AuditDomain.MARKET),
  /** A request's desired quantity / minimum quality / description was edited by its owner. */
  MARKET_REQUEST_UPDATED(AuditDomain.MARKET),
  /** A request was withdrawn from the board (deactivated) by its owner. */
  MARKET_REQUEST_DEACTIVATED(AuditDomain.MARKET),
  /** A member signalled they can supply a request ("Ich kann liefern"). */
  MARKET_REQUEST_INTEREST_SIGNALLED(AuditDomain.MARKET),
  /** A member withdrew their fulfilment signal from a request. */
  MARKET_REQUEST_INTEREST_WITHDRAWN(AuditDomain.MARKET),
  /** The Materialbörse audit log was exported as a PDF or JSON for a period. */
  MARKET_AUDIT_EXPORTED(AuditDomain.MARKET),
  /** Materialbörse audit rows older than an admin-chosen cutoff were purged (retention). */
  MARKET_AUDIT_PURGED(AuditDomain.MARKET),
  /** A ship was added to a hangar, by its owner or by an admin. */
  HANGAR_SHIP_CREATED(AuditDomain.HANGAR),
  /** A ship's type, name, insurance, fitted flag, location or origin was edited. */
  HANGAR_SHIP_UPDATED(AuditDomain.HANGAR),
  /** A ship's owning org unit was changed after creation (REQ-HANGAR-009). */
  HANGAR_SHIP_ORG_UNIT_CHANGED(AuditDomain.HANGAR),
  /** The owning org unit of a selection of ships was changed in one action (REQ-HANGAR-010). */
  HANGAR_SHIPS_BULK_ORG_UNIT_CHANGED(AuditDomain.HANGAR),
  /** The origin of a selection of ships was changed in one action (REQ-HANGAR-018). */
  HANGAR_SHIPS_BULK_ORIGIN_CHANGED(AuditDomain.HANGAR),
  /** A ship was deleted; mission units it crewed were detached first. */
  HANGAR_SHIP_DELETED(AuditDomain.HANGAR),
  /** A member emptied their own hangar in one go. */
  HANGAR_EMPTIED(AuditDomain.HANGAR),
  /**
   * A patch change deleted the in-game ships created before its live time — one summary event per
   * trigger with the ships and owners; the subject is the patch change (REQ-PATCH-017).
   */
  HANGAR_SHIPS_WIPED_BY_PATCH(AuditDomain.HANGAR),
  /** A hangar or Fleetview export was imported and created ships. */
  HANGAR_IMPORTED(AuditDomain.HANGAR),
  /** The fitted flag was cleared on every ship in the caller's scope. */
  HANGAR_FITTED_RESET(AuditDomain.HANGAR),
  /** A member set one home location on every ship they own. */
  HANGAR_HOME_LOCATION_SET(AuditDomain.HANGAR),
  /** A reconcile changed a member's loaners; target the member (REQ-HANGAR-036). */
  HANGAR_LOANERS_RECONCILED(AuditDomain.HANGAR),
  /** A loaner type was hidden or shown; subject the type, target the member (REQ-HANGAR-044). */
  HANGAR_LOANER_VISIBILITY_CHANGED(AuditDomain.HANGAR),
  /** A selection of loaners was hidden or shown; target the member (REQ-HANGAR-044). */
  HANGAR_LOANERS_BULK_VISIBILITY_CHANGED(AuditDomain.HANGAR),
  /** The hangar audit log was exported as a PDF or JSON for a period. */
  HANGAR_AUDIT_EXPORTED(AuditDomain.HANGAR),
  /** Hangar audit rows older than an admin-chosen cutoff were purged (retention). */
  HANGAR_AUDIT_PURGED(AuditDomain.HANGAR),
  /** A blueprint was added to a member's set, by the member or by an admin. */
  BLUEPRINT_ADDED(AuditDomain.BLUEPRINT),
  /** Several blueprints were added to a member's set in one request. */
  BLUEPRINT_BATCH_ADDED(AuditDomain.BLUEPRINT),
  /** An owned blueprint's acquisition date or note was edited. */
  BLUEPRINT_UPDATED(AuditDomain.BLUEPRINT),
  /** An owned blueprint was removed. */
  BLUEPRINT_REMOVED(AuditDomain.BLUEPRINT),
  /** A member removed every removable blueprint of their own set (REQ-INV-023). */
  BLUEPRINT_ALL_REMOVED(AuditDomain.BLUEPRINT),
  /** A blueprint export was imported into a member's set (REQ-INV-049). */
  BLUEPRINT_IMPORTED(AuditDomain.BLUEPRINT),
  /** A member turned global blueprint sharing on or off (REQ-INV-018). */
  BLUEPRINT_SHARING_CHANGED(AuditDomain.BLUEPRINT),
  /** An admin removed every removable blueprint of every member (REQ-INV-024). */
  BLUEPRINT_PURGED_ALL_USERS(AuditDomain.BLUEPRINT),
  /** A product joined the default blueprint set (REQ-INV-017). */
  BLUEPRINT_DEFAULT_ADDED(AuditDomain.BLUEPRINT),
  /** A product left the default blueprint set (REQ-INV-017). */
  BLUEPRINT_DEFAULT_REMOVED(AuditDomain.BLUEPRINT),
  /** Default blueprints were granted to members who lacked them; one event per provisioning run. */
  BLUEPRINT_DEFAULTS_GRANTED(AuditDomain.BLUEPRINT),
  /** The blueprint audit log was exported as a PDF or JSON for a period. */
  BLUEPRINT_AUDIT_EXPORTED(AuditDomain.BLUEPRINT),
  /** Blueprint audit rows older than an admin-chosen cutoff were purged (retention). */
  BLUEPRINT_AUDIT_PURGED(AuditDomain.BLUEPRINT),
  /**
   * A P4K run moved blueprint product name keys onto their produced items' GUID keys; one event per
   * run (REQ-INV-070).
   */
  BLUEPRINT_PRODUCT_KEYS_UPGRADED(AuditDomain.BLUEPRINT),
  /**
   * A member's fallback blueprint row merged into the GUID row of the same product (REQ-INV-070).
   */
  BLUEPRINT_PRODUCT_MERGED(AuditDomain.BLUEPRINT),
  /** An exchange client was registered (REQ-XCH-003). */
  EXCHANGE_CLIENT_CREATED(AuditDomain.CONNECTED_APPS),
  /** A registry client's fields or capabilities changed; the details name what changed. */
  EXCHANGE_CLIENT_UPDATED(AuditDomain.CONNECTED_APPS),
  /** A registry client was suspended. */
  EXCHANGE_CLIENT_SUSPENDED(AuditDomain.CONNECTED_APPS),
  /** A suspended registry client was activated again. */
  EXCHANGE_CLIENT_ACTIVATED(AuditDomain.CONNECTED_APPS),
  /** The global exchange switch was turned on or off. */
  EXCHANGE_SWITCH_CHANGED(AuditDomain.CONNECTED_APPS),
  /** The bank switch of the exchange was turned on or off; the details carry the new state. */
  BANK_EXCHANGE_SWITCH_CHANGED(AuditDomain.CONNECTED_APPS),
  /**
   * The job-order family switch or the job-order writes switch of the exchange was turned on or
   * off; the details carry the switch and its new state (REQ-OXCH-009).
   */
  JOB_ORDER_EXCHANGE_SWITCH_CHANGED(AuditDomain.CONNECTED_APPS),
  /** A member disconnected a whole exchange client from their account (REQ-XCH-008). */
  EXCHANGE_CLIENT_DISCONNECTED(AuditDomain.CONNECTED_APPS),
  /** A member disconnected one installation of an exchange client (REQ-XCH-008). */
  EXCHANGE_INSTALLATION_DISCONNECTED(AuditDomain.CONNECTED_APPS),
  /**
   * A departed member's exchange access was ended: revocations for every client, consents removed,
   * sessions ended (REQ-XCH-008).
   */
  EXCHANGE_MEMBER_DEPARTED(AuditDomain.CONNECTED_APPS),
  /**
   * A client's writes to one member's entries were undone since a point in time, by the member
   * (REQ-XCH-022) or within an admin's bulk undo (REQ-XCH-034).
   */
  EXCHANGE_CHANGES_UNDONE(AuditDomain.CONNECTED_APPS),
  /** The member confirmed a change set the mass-change guard held back (REQ-XCH-021). */
  EXCHANGE_MASS_CHANGE_CONFIRMED(AuditDomain.CONNECTED_APPS),
  /** An admin started undoing a client's writes for every member (REQ-XCH-034). */
  EXCHANGE_BULK_UNDO_STARTED(AuditDomain.CONNECTED_APPS),
  /** An admin's bulk undo of a client ended, completed or failed (REQ-XCH-034). */
  EXCHANGE_BULK_UNDO_FINISHED(AuditDomain.CONNECTED_APPS),
  /**
   * The nightly retention sweep deleted disconnected installations and client revocations past
   * their retention; the details carry only the counts (REQ-XCH-035).
   */
  EXCHANGE_CONNECTIONS_PURGED(AuditDomain.CONNECTED_APPS),
  /** A member turned the withholding of their name from connected applications on or off. */
  EXCHANGE_NAME_WITHHOLDING_CHANGED(AuditDomain.CONNECTED_APPS),
  /** The connected-applications audit log was exported as a PDF or JSON for a period. */
  CONNECTED_APPS_AUDIT_EXPORTED(AuditDomain.CONNECTED_APPS),
  /** Connected-applications audit rows older than an admin-chosen cutoff were purged. */
  CONNECTED_APPS_AUDIT_PURGED(AuditDomain.CONNECTED_APPS),
  /** A unit raised a need (REQ-SUP-003). */
  NEED_RAISED(AuditDomain.SUPPLY),
  /** A need's amount, priority, purchasable flag or job-order link changed (REQ-SUP-003). */
  NEED_UPDATED(AuditDomain.SUPPLY),
  /** A need was paused (REQ-SUP-005). */
  NEED_PAUSED(AuditDomain.SUPPLY),
  /** A paused need was opened again (REQ-SUP-005). */
  NEED_RESUMED(AuditDomain.SUPPLY),
  /** A need was withdrawn (REQ-SUP-005). */
  NEED_WITHDRAWN(AuditDomain.SUPPLY),
  /** A need reached its amount and was fulfilled (REQ-SUP-005). */
  NEED_FULFILLED(AuditDomain.SUPPLY),
  /** A member pledged a donation (REQ-SUP-007). */
  DONATION_PLEDGED(AuditDomain.SUPPLY),
  /** A receiving unit confirmed a donation, in full or in part (REQ-SUP-009). */
  DONATION_RECEIVED(AuditDomain.SUPPLY),
  /** A receiving unit declined a pledge (REQ-SUP-010). */
  DONATION_DECLINED(AuditDomain.SUPPLY),
  /** A donor withdrew a pledge (REQ-SUP-010). */
  DONATION_WITHDRAWN(AuditDomain.SUPPLY),
  /**
   * A patch change wiped the stock pledges were earmarked on, and the pledges were withdrawn — one
   * summary event per trigger with the count; the subject is the patch change (REQ-PATCH-017).
   */
  DONATIONS_WITHDRAWN_BY_PATCH(AuditDomain.SUPPLY),
  /** A receiving unit recorded a donation it already received (REQ-SUP-011). */
  DONATION_RECORDED(AuditDomain.SUPPLY),
  /** An admin changed what an org unit does in the supply module (REQ-SUP-002). */
  SUPPLY_UNIT_SETTING_CHANGED(AuditDomain.SUPPLY),
  /** An admin switched the supply surface on or off or changed the governing Bereich. */
  SUPPLY_SETTINGS_CHANGED(AuditDomain.SUPPLY),
  /** The supply audit log was exported as a PDF or JSON for a period. */
  SUPPLY_AUDIT_EXPORTED(AuditDomain.SUPPLY),
  /** Supply audit rows older than an admin-chosen cutoff were purged. */
  SUPPLY_AUDIT_PURGED(AuditDomain.SUPPLY),
  /** A delegate created a trade deal (REQ-PUR-007). */
  DEAL_CREATED(AuditDomain.PURCHASING),
  /** A draft deal was edited (REQ-PUR-007). */
  DEAL_UPDATED(AuditDomain.PURCHASING),
  /** A deal was cancelled before any money was confirmed (REQ-PUR-022). */
  DEAL_CANCELLED(AuditDomain.PURCHASING),
  /** A money tranche was requested from the bank (REQ-PUR-012). */
  DEAL_TRANCHE_REQUESTED(AuditDomain.PURCHASING),
  /** The bank confirmed a tranche (REQ-PUR-014). */
  DEAL_TRANCHE_FUNDED(AuditDomain.PURCHASING),
  /** The bank rejected or cancelled a tranche request (REQ-PUR-014). */
  DEAL_TRANCHE_REFUSED(AuditDomain.PURCHASING),
  /** A delegate recorded a delivery (REQ-PUR-015). */
  DEAL_DELIVERY_RECORDED(AuditDomain.PURCHASING),
  /** The raising unit accepted a delivery in full or in part (REQ-PUR-016). */
  DEAL_DELIVERY_ACCEPTED(AuditDomain.PURCHASING),
  /** The raising unit rejected a delivery in full (REQ-PUR-016). */
  DEAL_DELIVERY_REJECTED(AuditDomain.PURCHASING),
  /** A delegate closed the delivery of a deal (REQ-PUR-015). */
  DEAL_DELIVERY_CLOSED(AuditDomain.PURCHASING),
  /** A delegate recorded the settlement figures of a deal (REQ-PUR-017). */
  DEAL_SETTLEMENT_RECORDED(AuditDomain.PURCHASING),
  /** A deal was settled and its remainder returned (REQ-PUR-017). */
  DEAL_SETTLED(AuditDomain.PURCHASING),
  /** A deal ended with money out and no goods accepted (REQ-PUR-017). */
  DEAL_FAILED(AuditDomain.PURCHASING),
  /** A partner was created (REQ-PUR-004). */
  PARTNER_CREATED(AuditDomain.PURCHASING),
  /** A partner was edited (REQ-PUR-004). */
  PARTNER_UPDATED(AuditDomain.PURCHASING),
  /** A partner was blocked (REQ-PUR-004). */
  PARTNER_BLOCKED(AuditDomain.PURCHASING),
  /** A partner was unblocked (REQ-PUR-004). */
  PARTNER_UNBLOCKED(AuditDomain.PURCHASING),
  /** An individual partner was erased on request (REQ-PUR-006). */
  PARTNER_ERASED(AuditDomain.PURCHASING),
  /** A member was appointed Handelsbeauftragter (REQ-PUR-003). */
  DELEGATE_APPOINTED(AuditDomain.PURCHASING),
  /** An appointment was revoked (REQ-PUR-003). */
  DELEGATE_REVOKED(AuditDomain.PURCHASING),
  /** A delegate's monthly limit changed (REQ-PUR-003). */
  DELEGATE_LIMIT_CHANGED(AuditDomain.PURCHASING),
  /** Purchasing was paused, globally or for one unit (REQ-PUR-019). */
  PURCHASING_PAUSED(AuditDomain.PURCHASING),
  /** Purchasing was resumed (REQ-PUR-019). */
  PURCHASING_RESUMED(AuditDomain.PURCHASING),
  /** The purchasing settings or the feature switch changed (REQ-PUR-002). */
  PURCHASING_SETTINGS_CHANGED(AuditDomain.PURCHASING),
  /** The risk-class table changed (REQ-PUR-011). */
  RISK_CLASSES_CHANGED(AuditDomain.PURCHASING),
  /** The Ankauf audit log was exported (REQ-AUDIT-004). */
  PURCHASING_AUDIT_EXPORTED(AuditDomain.PURCHASING),
  /** The Ankauf audit log was purged (REQ-AUDIT-004). */
  PURCHASING_AUDIT_PURGED(AuditDomain.PURCHASING),
  /** An admin uploaded a P4K catalogue and enqueued its PREVIEW (REQ-P4K-046). */
  CATALOGUE_P4K_PREVIEW_ENQUEUED(AuditDomain.CATALOGUE),
  /** A P4K APPLY recorded its run, with the Build and the counts per kind (REQ-P4K-046). */
  CATALOGUE_P4K_APPLIED(AuditDomain.CATALOGUE),
  /** The concept marks and loaners a P4K APPLY left were settled (REQ-HANGAR-036). */
  CATALOGUE_P4K_LOANERS_SETTLED(AuditDomain.CATALOGUE),
  /** A P4K sweep of one kind ran on the admin's mass-guard override (REQ-P4K-012). */
  CATALOGUE_P4K_MASS_GUARD_OVERRIDDEN(AuditDomain.CATALOGUE),
  /** An admin resolved a P4K review case by keeping the row (REQ-P4K-016). */
  CATALOGUE_P4K_REVIEW_KEPT(AuditDomain.CATALOGUE),
  /** An admin resolved a P4K review case by hiding the row (REQ-P4K-016). */
  CATALOGUE_P4K_REVIEW_HIDDEN(AuditDomain.CATALOGUE),
  /** An admin resolved a material's missing resource group by picking one (REQ-P4K-025). */
  CATALOGUE_P4K_REVIEW_GROUP_ASSIGNED(AuditDomain.CATALOGUE),
  /** An admin assigned the material of a resource that joins no single commodity (REQ-P4K-024). */
  CATALOGUE_P4K_REVIEW_MATERIAL_ASSIGNED(AuditDomain.CATALOGUE),

  /** An admin confirmed a verified P4K catalogue proposal. */
  CATALOGUE_P4K_REVIEW_APPLIED(AuditDomain.CATALOGUE),

  /** An admin queued a ship identity repair for a compatible P4K import. */
  CATALOGUE_P4K_REVIEW_REPAIR_QUEUED(AuditDomain.CATALOGUE),

  /** An admin withdrew a queued ship identity repair. */
  CATALOGUE_P4K_REVIEW_REPAIR_CANCELLED(AuditDomain.CATALOGUE),
  /** An admin linked a UEX location to a starmap object by hand (REQ-P4K-035). */
  CATALOGUE_STARMAP_LINK_SET(AuditDomain.CATALOGUE),
  /** An admin unlinked a UEX location from the starmap by hand (REQ-P4K-035). */
  CATALOGUE_STARMAP_LINK_CLEARED(AuditDomain.CATALOGUE),
  /** An admin handed a UEX location's starmap link back to the P4K import (REQ-P4K-035). */
  CATALOGUE_STARMAP_LINK_RELEASED(AuditDomain.CATALOGUE),
  /** An admin set a starmap object visible or hidden, or back to the rule (REQ-P4K-038). */
  CATALOGUE_STARMAP_VISIBILITY_OVERRIDDEN(AuditDomain.CATALOGUE),
  /** An admin hid a game item as not obtainable in the game, or offered it again (REQ-P4K-048). */
  CATALOGUE_GAME_ITEM_OBTAINABILITY_CHANGED(AuditDomain.CATALOGUE),
  /** An admin linked a P4K shop to a UEX terminal by hand (REQ-P4K-043). */
  CATALOGUE_SHOP_LINK_SET(AuditDomain.CATALOGUE),
  /** An admin unlinked a P4K shop from its UEX terminal by hand (REQ-P4K-043). */
  CATALOGUE_SHOP_LINK_CLEARED(AuditDomain.CATALOGUE),
  /** An admin handed a P4K shop's terminal link back to the P4K import (REQ-P4K-043). */
  CATALOGUE_SHOP_LINK_RELEASED(AuditDomain.CATALOGUE),
  /** An admin created a storage place on a starmap object (REQ-P4K-036). */
  CATALOGUE_STORAGE_PLACE_CREATED(AuditDomain.CATALOGUE),
  /** An admin deleted sync-report rows older than a chosen age. */
  CATALOGUE_SYNC_REPORTS_DELETED(AuditDomain.CATALOGUE),
  /**
   * A UEX, SC Wiki or RSI loaner article sync run finished, with its outcome and committed counts.
   */
  CATALOGUE_SYNC_RUN_FINISHED(AuditDomain.CATALOGUE),
  /** An admin read the RSI loaner article at once ("read now", REQ-HANGAR-025). */
  CATALOGUE_LOANER_MATRIX_READ_REQUESTED(AuditDomain.CATALOGUE),
  /** An admin confirmed the ship types an open loaner matrix text maps to (REQ-HANGAR-027). */
  CATALOGUE_LOANER_TEXT_CONFIRMED(AuditDomain.CATALOGUE),
  /** An admin changed the ship types a confirmed loaner matrix text maps to (REQ-HANGAR-027). */
  CATALOGUE_LOANER_TEXT_REMAPPED(AuditDomain.CATALOGUE),
  /** An admin set a loaner matrix text to ignore (REQ-HANGAR-027). */
  CATALOGUE_LOANER_TEXT_IGNORED(AuditDomain.CATALOGUE),
  /** An admin mapped an ignored loaner matrix text to ship types (REQ-HANGAR-027). */
  CATALOGUE_LOANER_TEXT_UNIGNORED(AuditDomain.CATALOGUE),
  /**
   * A kept loaner matrix revision came into force, automatically, past the threshold or rolled back
   * to by an admin, with its {@code mode} (REQ-HANGAR-031, REQ-HANGAR-039).
   */
  CATALOGUE_LOANER_REVISION_APPLIED(AuditDomain.CATALOGUE),
  /** An admin set a loaner pair to grant or not to grant (REQ-HANGAR-038). */
  CATALOGUE_LOANER_PAIR_OVERRIDE_SET(AuditDomain.CATALOGUE),
  /** An admin set a loaner pair back to automatic (REQ-HANGAR-038). */
  CATALOGUE_LOANER_PAIR_OVERRIDE_CLEARED(AuditDomain.CATALOGUE),
  /** An admin created a material. */
  CATALOGUE_MATERIAL_CREATED(AuditDomain.CATALOGUE),
  /** An admin edited a material. */
  CATALOGUE_MATERIAL_UPDATED(AuditDomain.CATALOGUE),
  /**
   * An admin's edit made a material's resource group or refined material an override no P4K APPLY
   * writes over (REQ-P4K-024, REQ-P4K-025).
   */
  CATALOGUE_MATERIAL_P4K_OVERRIDE_SET(AuditDomain.CATALOGUE),
  /** An admin handed a material's overridden field back to the P4K import (REQ-P4K-024/025). */
  CATALOGUE_MATERIAL_P4K_OVERRIDE_RELEASED(AuditDomain.CATALOGUE),
  /** An admin deleted a material. */
  CATALOGUE_MATERIAL_DELETED(AuditDomain.CATALOGUE),
  /**
   * A P4K APPLY hid a UEX commodity no game source knows, or lifted that hide (REQ-P4K-075); the
   * details say which.
   */
  CATALOGUE_MATERIAL_SOURCELESS_VISIBILITY_CHANGED(AuditDomain.CATALOGUE),
  /**
   * A P4K APPLY retired a leftover material no member uses: it hid the row, or deleted it once the
   * row handed its identity to its twin (REQ-P4K-076…078); the details say which.
   */
  CATALOGUE_MATERIAL_LEFTOVER_RETIRED(AuditDomain.CATALOGUE),
  /**
   * A material a second UEX listing keeps beside the material holding the P4K GUID was merged into
   * it (REQ-DATA-046).
   */
  CATALOGUE_MATERIAL_MERGED(AuditDomain.CATALOGUE),
  /** An admin created a material category. */
  CATALOGUE_MATERIAL_CATEGORY_CREATED(AuditDomain.CATALOGUE),
  /** An admin renamed a material category. */
  CATALOGUE_MATERIAL_CATEGORY_UPDATED(AuditDomain.CATALOGUE),
  /** An admin deleted a material category. */
  CATALOGUE_MATERIAL_CATEGORY_DELETED(AuditDomain.CATALOGUE),
  /** An admin created a material external alias. */
  CATALOGUE_MATERIAL_ALIAS_CREATED(AuditDomain.CATALOGUE),
  /** An admin edited a material external alias. */
  CATALOGUE_MATERIAL_ALIAS_UPDATED(AuditDomain.CATALOGUE),
  /** An admin deleted a material external alias. */
  CATALOGUE_MATERIAL_ALIAS_DELETED(AuditDomain.CATALOGUE),
  /** An admin hid or showed a manufacturer. */
  CATALOGUE_MANUFACTURER_VISIBILITY_CHANGED(AuditDomain.CATALOGUE),
  /** An admin chose which SC Wiki entry of a manufacturer listed twice in the Wiki is primary. */
  CATALOGUE_MANUFACTURER_WIKI_PRIMARY_CHANGED(AuditDomain.CATALOGUE),
  /**
   * A manufacturer row only UEX created was merged into the row of the same brand that holds a P4K
   * GUID (REQ-DATA-045).
   */
  CATALOGUE_MANUFACTURER_MERGED(AuditDomain.CATALOGUE),
  /** An admin hid or showed a ship type. */
  CATALOGUE_SHIP_TYPE_VISIBILITY_CHANGED(AuditDomain.CATALOGUE),
  /** A ship type created a second time was merged into the ship type of the same game ship. */
  CATALOGUE_SHIP_TYPE_MERGED(AuditDomain.CATALOGUE),
  /**
   * An admin changed a ship type's concept-ship override; the details carry its {@code from} and
   * {@code to} (REQ-P4K-081).
   */
  CATALOGUE_SHIP_TYPE_CONCEPT_OVERRIDE_CHANGED(AuditDomain.CATALOGUE),
  /**
   * A ship type became a concept ship or stopped being one; the details carry the {@code cause} and
   * the type status {@code from} and {@code to} (REQ-P4K-081).
   */
  CATALOGUE_SHIP_TYPE_CONCEPT_MARK_CHANGED(AuditDomain.CATALOGUE),
  /** A row a second UEX listing created was merged into the game row of the same item. */
  CATALOGUE_ITEM_MERGED(AuditDomain.CATALOGUE),
  /** An admin created a location. */
  CATALOGUE_LOCATION_CREATED(AuditDomain.CATALOGUE),
  /** An admin edited a location. */
  CATALOGUE_LOCATION_UPDATED(AuditDomain.CATALOGUE),
  /** An admin deleted a location. */
  CATALOGUE_LOCATION_DELETED(AuditDomain.CATALOGUE),
  /** An admin hid or showed a terminal. */
  CATALOGUE_TERMINAL_VISIBILITY_CHANGED(AuditDomain.CATALOGUE),
  /** An admin pinned a terminal's loading dock. */
  CATALOGUE_TERMINAL_LOADING_DOCK_OVERRIDDEN(AuditDomain.CATALOGUE),
  /** An admin released a terminal's loading-dock pin. */
  CATALOGUE_TERMINAL_LOADING_DOCK_OVERRIDE_CLEARED(AuditDomain.CATALOGUE),
  /** An admin pinned a terminal's auto-load flag. */
  CATALOGUE_TERMINAL_AUTO_LOAD_OVERRIDDEN(AuditDomain.CATALOGUE),
  /** An admin released a terminal's auto-load pin. */
  CATALOGUE_TERMINAL_AUTO_LOAD_OVERRIDE_CLEARED(AuditDomain.CATALOGUE),
  /** An admin pinned a city's loading dock. */
  CATALOGUE_CITY_LOADING_DOCK_OVERRIDDEN(AuditDomain.CATALOGUE),
  /** An admin released a city's loading-dock pin. */
  CATALOGUE_CITY_LOADING_DOCK_OVERRIDE_CLEARED(AuditDomain.CATALOGUE),
  /** An admin pinned an outpost's loading dock. */
  CATALOGUE_OUTPOST_LOADING_DOCK_OVERRIDDEN(AuditDomain.CATALOGUE),
  /** An admin released an outpost's loading-dock pin. */
  CATALOGUE_OUTPOST_LOADING_DOCK_OVERRIDE_CLEARED(AuditDomain.CATALOGUE),
  /** An admin pinned a POI's loading dock. */
  CATALOGUE_POI_LOADING_DOCK_OVERRIDDEN(AuditDomain.CATALOGUE),
  /** An admin released a POI's loading-dock pin. */
  CATALOGUE_POI_LOADING_DOCK_OVERRIDE_CLEARED(AuditDomain.CATALOGUE),
  /** An admin pinned a space station's loading dock. */
  CATALOGUE_SPACE_STATION_LOADING_DOCK_OVERRIDDEN(AuditDomain.CATALOGUE),
  /** An admin released a space station's loading-dock pin. */
  CATALOGUE_SPACE_STATION_LOADING_DOCK_OVERRIDE_CLEARED(AuditDomain.CATALOGUE),
  /** An admin created a star system. */
  CATALOGUE_STAR_SYSTEM_CREATED(AuditDomain.CATALOGUE),
  /** An admin edited a star system. */
  CATALOGUE_STAR_SYSTEM_UPDATED(AuditDomain.CATALOGUE),
  /** An admin deleted a star system. */
  CATALOGUE_STAR_SYSTEM_DELETED(AuditDomain.CATALOGUE),
  /** An admin created a frequency type. */
  CATALOGUE_FREQUENCY_TYPE_CREATED(AuditDomain.CATALOGUE),
  /** An admin edited a frequency type. */
  CATALOGUE_FREQUENCY_TYPE_UPDATED(AuditDomain.CATALOGUE),
  /** An admin deactivated a frequency type. */
  CATALOGUE_FREQUENCY_TYPE_DEACTIVATED(AuditDomain.CATALOGUE),
  /** An admin reactivated a frequency type. */
  CATALOGUE_FREQUENCY_TYPE_ACTIVATED(AuditDomain.CATALOGUE),
  /** An admin reordered the frequency types. */
  CATALOGUE_FREQUENCY_TYPES_REORDERED(AuditDomain.CATALOGUE),
  /** An admin created a job type. */
  CATALOGUE_JOB_TYPE_CREATED(AuditDomain.CATALOGUE),
  /** An admin edited a job type. */
  CATALOGUE_JOB_TYPE_UPDATED(AuditDomain.CATALOGUE),
  /** An admin deactivated a job type. */
  CATALOGUE_JOB_TYPE_DEACTIVATED(AuditDomain.CATALOGUE),
  /** An admin reactivated a job type. */
  CATALOGUE_JOB_TYPE_ACTIVATED(AuditDomain.CATALOGUE),
  /** The Katalog audit log was exported (REQ-AUDIT-003). */
  CATALOGUE_AUDIT_EXPORTED(AuditDomain.CATALOGUE),
  /** The Katalog audit log was purged (REQ-AUDIT-004). */
  CATALOGUE_AUDIT_PURGED(AuditDomain.CATALOGUE),
  /**
   * An admin triggered a patch change; the subject is the patch change with its label, the details
   * carry the kind, the live time, the options and the counts (REQ-PATCH-009).
   */
  PATCH_CHANGE_TRIGGERED(AuditDomain.PATCH_CHANGE),
  /** An admin corrected a patch change's label; the details carry the old and the new label. */
  PATCH_CHANGE_LABEL_CORRECTED(AuditDomain.PATCH_CHANGE),
  /**
   * An admin ended a home-location phase early; the subject is the patch change with its label, the
   * details carry how many members were still pending (REQ-PATCH-027).
   */
  PATCH_CHANGE_PHASE_ENDED(AuditDomain.PATCH_CHANGE),
  /**
   * A member relocated after the home-location choice; the subject and the target are the member,
   * the details carry the patch change, the location, the moved row and ship counts and who chose
   * (REQ-PATCH-027).
   */
  PATCH_CHANGE_RELOCATED(AuditDomain.PATCH_CHANGE),
  /**
   * A member's profile setting "my home location" changed; the subject and the target are the
   * member, the details carry the location and whether the member or a relocation set it
   * (REQ-PATCH-032).
   */
  HOME_LOCATION_PREFERENCE_SET(AuditDomain.PATCH_CHANGE),
  /** The patch-change audit log was exported (REQ-AUDIT-003). */
  PATCH_CHANGE_AUDIT_EXPORTED(AuditDomain.PATCH_CHANGE),
  /** The patch-change audit log was purged (REQ-AUDIT-004). */
  PATCH_CHANGE_AUDIT_PURGED(AuditDomain.PATCH_CHANGE);

  /** The functional area this event type belongs to; pins the persisted {@code domain} column. */
  private final @NotNull AuditDomain domain;

  /**
   * The functional area this event type belongs to.
   *
   * @return the owning {@link AuditDomain}
   */
  public @NotNull AuditDomain domain() {
    return domain;
  }
}
