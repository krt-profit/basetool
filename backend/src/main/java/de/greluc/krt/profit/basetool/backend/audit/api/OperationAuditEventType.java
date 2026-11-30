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
 * The audit event types of Operationen, the operations and their payouts ({@link
 * AuditDomain#OPERATION}, REQ-AUDIT-001); each is stored under its constant name.
 */
public enum OperationAuditEventType implements AuditEventType {
  /** An operation was created. */
  OPERATION_CREATED,
  /** An operation was edited (name / description / status; details name a status change). */
  OPERATION_UPDATED,
  /** An operation was hard-deleted (its missions are unlinked, not deleted). */
  OPERATION_DELETED,
  /** A participant's payout status on an operation was toggled paid / unpaid. */
  OPERATION_PAYOUT_TOGGLED,
  /** The operation audit log was exported as a PDF or JSON for a period. */
  OPERATION_AUDIT_EXPORTED,
  /** Operation audit rows older than an admin-chosen cutoff were purged (retention). */
  OPERATION_AUDIT_PURGED;

  /**
   * Returns {@link AuditDomain#OPERATION}, the area every type of this enum belongs to.
   *
   * @return {@link AuditDomain#OPERATION}
   */
  @Override
  public @NotNull AuditDomain domain() {
    return AuditDomain.OPERATION;
  }
}
