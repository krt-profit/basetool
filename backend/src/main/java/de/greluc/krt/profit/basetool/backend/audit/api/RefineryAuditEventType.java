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
 * The audit event types of Raffinerieverwaltung, the refinery orders and their reference data
 * ({@link AuditDomain#REFINERY}, REQ-AUDIT-001); each is stored under its constant name.
 */
public enum RefineryAuditEventType implements AuditEventType {
  /** A refinery order was created. */
  REFINERY_ORDER_CREATED,
  /** A refinery order was edited (incl. status moves folded into details). */
  REFINERY_ORDER_UPDATED,
  /** A refinery order was cancelled (soft-delete to status CANCELED). */
  REFINERY_ORDER_CANCELED,
  /** A refinery order was removed with its goods (REQ-XCH-055, REQ-XCH-056). */
  REFINERY_ORDER_DELETED,
  /** The undo of a client's delete recreated a refinery order under its ids (REQ-XCH-056). */
  REFINERY_ORDER_RESTORED,
  /** A refinery order was completed, storing its yields to inventory. */
  REFINERY_ORDER_STORED,
  /** An admin created a refining-method reference row. */
  REFINERY_METHOD_CREATED,
  /** An admin edited a refining-method reference row (name/description). */
  REFINERY_METHOD_UPDATED,
  /** An admin deleted a refining-method reference row. */
  REFINERY_METHOD_DELETED,
  /** The scheduled UEX refining-method sync ran — one summarizing event per run. */
  REFINERY_METHODS_SYNCED,
  /** The scheduled UEX refinery-yield sync ran — one summarizing event per run. */
  REFINERY_YIELDS_SYNCED,
  /** A deleted user's refinery orders were bulk-reassigned to the fallback admin. */
  REFINERY_ORDERS_REASSIGNED,
  /** A refinery good was linked to the material its own was merged into (REQ-DATA-046). */
  REFINERY_CATALOGUE_REASSIGNED,
  /**
   * A patch change cancelled the running refinery orders started before its live time — one summary
   * event per trigger with the count; the subject is the patch change (REQ-PATCH-006).
   */
  REFINERY_ORDERS_CANCELED_BY_PATCH,
  /** The refinery audit log was exported as a PDF or JSON for a period. */
  REFINERY_AUDIT_EXPORTED,
  /** Refinery audit rows older than an admin-chosen cutoff were purged (retention). */
  REFINERY_AUDIT_PURGED;

  /**
   * Returns {@link AuditDomain#REFINERY}, the area every type of this enum belongs to.
   *
   * @return {@link AuditDomain#REFINERY}
   */
  @Override
  public @NotNull AuditDomain domain() {
    return AuditDomain.REFINERY;
  }
}
