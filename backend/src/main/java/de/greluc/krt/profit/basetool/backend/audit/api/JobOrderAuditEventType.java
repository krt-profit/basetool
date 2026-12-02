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
 * The audit event types of Auftragsverwaltung, the job orders ({@link AuditDomain#JOB_ORDER},
 * REQ-AUDIT-001); each is stored under its constant name.
 */
public enum JobOrderAuditEventType implements AuditEventType {
  /** A job-order line was linked to the surviving catalogue item or material. */
  JOB_ORDER_ITEM_CATALOGUE_REASSIGNED,
  /** A material job order was created. */
  JOB_ORDER_CREATED,
  /** A member created an aUEC order through an exchange client (REQ-OXCH-004). */
  JOB_ORDER_CREATED_VIA_CLIENT,
  /** Actual aUEC reported as purpose-bound to one order. */
  JOB_ORDER_MONEY_PROVIDED,
  /**
   * An effective aUEC movement other than a provision was booked on an order: a collection,
   * handover, purpose handover, requester return, release, shortage or settlement, on a personal
   * holding or a Bank account position.
   */
  JOB_ORDER_MONEY_MOVED,
  /** The authoritative Bank decision changed a linked order attempt. */
  JOB_ORDER_MONEY_BANK_DECIDED,
  /**
   * A correction revised the effective amounts of earlier money facts of an order, listed in the
   * details; correcting a move between two orders records one event on each.
   */
  JOB_ORDER_MONEY_CORRECTED,
  /**
   * The same person's purpose-bound aUEC moved fee-free to another order: one event on the source
   * order (kind {@code PURPOSE_OUTFLOW}) and one on the destination (kind {@code PURPOSE_INFLOW}).
   */
  JOB_ORDER_MONEY_REASSIGNED,
  /**
   * The order's responsible writer named, linked, re-linked or merged an aUEC holder; the holder's
   * recorded money facts stay unchanged.
   */
  JOB_ORDER_MONEY_HOLDER_IDENTITY_CHANGED,
  /**
   * A requester recipient of an aUEC order was designated (an account, a holder, an accountless
   * name or a Bank account), retired, or corrected to another identity.
   */
  JOB_ORDER_MONEY_RECIPIENT_CHANGED,
  /**
   * A web writer changed an aUEC order's target amount, which can complete or reopen the order; the
   * details carry the previous and the new target.
   */
  JOB_ORDER_MONEY_TARGET_CHANGED,
  /** A member changed an aUEC order's target through an exchange client (REQ-OXCH-007). */
  JOB_ORDER_TARGET_CHANGED_VIA_CLIENT,
  /** A unit's outstanding aUEC commitment changed. */
  JOB_ORDER_MONEY_COMMITMENT_CHANGED,
  /**
   * A patch change's currency wipe booked the aUEC shortages, cancelled the waiting Bank attempts
   * and ended the commitments: one summary event per trigger with the counts, whose subject is the
   * patch change (REQ-PATCH-046).
   */
  JOB_ORDER_MONEY_CURRENCY_WIPED,
  /** An item job order was created. */
  JOB_ORDER_ITEM_CREATED,
  /** A material job order was edited (materials/handle/requesting unit). */
  JOB_ORDER_UPDATED,
  /**
   * A member changed an aUEC order's comment through an exchange client; the text is never recorded
   * (REQ-OXCH-008).
   */
  JOB_ORDER_COMMENT_CHANGED_VIA_CLIENT,
  /** An item job order was edited (item lines rebuilt). */
  JOB_ORDER_ITEM_UPDATED,
  /** A job order's status was changed via the status endpoint. */
  JOB_ORDER_STATUS_CHANGED,
  /** A member cancelled an aUEC order through an exchange client (REQ-OXCH-006). */
  JOB_ORDER_CANCELLED_VIA_CLIENT,
  /** A job order was moved to a new priority slot. */
  JOB_ORDER_PRIORITY_CHANGED,
  /**
   * An item order's blueprint-coverage variant-counting mode was toggled (with/without variants).
   */
  JOB_ORDER_BLUEPRINT_COUNTING_CHANGED,
  /** A job order was hard-deleted (label snapshotted into details before deletion). */
  JOB_ORDER_DELETED,
  /** A job order reached COMPLETED — the single funnel for manual and auto-completion. */
  JOB_ORDER_COMPLETED,
  /** A job order's responsible (processing) org unit was reassigned. */
  JOB_ORDER_REASSIGNED,
  /** A user was added as a job-order assignee. */
  JOB_ORDER_ASSIGNEE_ADDED,
  /** A user was removed as a job-order assignee. */
  JOB_ORDER_ASSIGNEE_REMOVED,
  /** An assignee's free-text note was set (note body never stored — length only). */
  JOB_ORDER_ASSIGNEE_NOTE_SET,
  /** An assignee's free-text note was cleared. */
  JOB_ORDER_ASSIGNEE_NOTE_CLEARED,
  /**
   * A user who is not a direct member of the order's processing unit was added as an assignee,
   * which grants them read visibility of the order (REQ-ORDERS-047).
   */
  JOB_ORDER_EXTERNAL_ASSIGNEE_ADDED,
  /**
   * A user who is not a direct member of the order's processing unit was removed as an assignee,
   * ending the read visibility the entry granted (REQ-ORDERS-047).
   */
  JOB_ORDER_EXTERNAL_ASSIGNEE_REMOVED,
  /**
   * A user became an assignee automatically through money they brought to an aUEC order: a
   * Kartellbank deposit the Bank posted, or a unit's money commitment they recorded
   * (REQ-ORDERS-080); the details carry the cause and whether the assignee is external.
   */
  JOB_ORDER_ASSIGNEE_AUTO_ADDED,
  /** A material requirement bucket was unlinked from a job order. */
  JOB_ORDER_MATERIAL_UNLINKED,
  /** A single inventory row was detached from a job order. */
  JOB_ORDER_INVENTORY_UNLINKED,
  /**
   * A patch change wiped stock earmarked for job orders — one summary event per trigger with the
   * number of orders affected; the subject is the patch change (REQ-PATCH-017).
   */
  JOB_ORDERS_STOCK_WIPED_BY_PATCH,
  /** A material handover was recorded against a job order. */
  JOB_ORDER_HANDOVER_CREATED,
  /** An item handover was recorded against a job order. */
  JOB_ORDER_ITEM_HANDOVER_CREATED,
  /** A production booking was recorded against an item order (units manufactured). */
  JOB_ORDER_PRODUCTION_BOOKED,
  /** A squadron claim on a job order was created or updated (upsert). */
  JOB_ORDER_CLAIM_UPSERTED,
  /** A squadron claim was withdrawn. */
  JOB_ORDER_CLAIM_WITHDRAWN,
  /** A Staffel began active support for a job order. */
  JOB_ORDER_PARTICIPATION_ENROLLED,
  /**
   * A Staffel began active support automatically because a new assignee is a member of it and of no
   * other Staffel that may support the order (REQ-ORDERS-080); the assignee is the target user.
   */
  JOB_ORDER_PARTICIPATION_AUTO_ENROLLED,
  /** An active supporting participation ended. */
  JOB_ORDER_PARTICIPATION_ENDED,
  /** A quality tier was added to the catalogue (REQ-ORDERS-036). */
  QUALITY_TIER_CREATED,
  /** A quality tier's code, labels, order or floor was changed. */
  QUALITY_TIER_UPDATED,
  /** A quality tier was withdrawn from the pickers; existing references keep it. */
  QUALITY_TIER_DEACTIVATED,
  /** An unreferenced quality tier was deleted. */
  QUALITY_TIER_DELETED,
  /** The job-order audit log was exported as a PDF or JSON for a period. */
  JOB_ORDER_AUDIT_EXPORTED,
  /** Job-order audit rows older than an admin-chosen cutoff were purged (retention). */
  JOB_ORDER_AUDIT_PURGED;

  /**
   * Returns {@link AuditDomain#JOB_ORDER}, the area every type of this enum belongs to.
   *
   * @return {@link AuditDomain#JOB_ORDER}
   */
  @Override
  public @NotNull AuditDomain domain() {
    return AuditDomain.JOB_ORDER;
  }
}
