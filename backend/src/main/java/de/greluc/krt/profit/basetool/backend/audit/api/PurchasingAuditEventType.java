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
 * The audit event types of Ankauf, the trade deals, partners and delegates ({@link
 * AuditDomain#PURCHASING}, REQ-AUDIT-001); each is stored under its constant name.
 */
public enum PurchasingAuditEventType implements AuditEventType {
  /** A purchasing deal was linked to the surviving catalogue item or material. */
  PURCHASING_CATALOGUE_REASSIGNED,
  /** A delegate created a trade deal (REQ-PUR-007). */
  DEAL_CREATED,
  /** A draft deal was edited (REQ-PUR-007). */
  DEAL_UPDATED,
  /** A deal was cancelled before any money was confirmed (REQ-PUR-022). */
  DEAL_CANCELLED,
  /** A money tranche was requested from the bank (REQ-PUR-012). */
  DEAL_TRANCHE_REQUESTED,
  /** The bank confirmed a tranche (REQ-PUR-014). */
  DEAL_TRANCHE_FUNDED,
  /** The bank rejected or cancelled a tranche request (REQ-PUR-014). */
  DEAL_TRANCHE_REFUSED,
  /** A delegate recorded a delivery (REQ-PUR-015). */
  DEAL_DELIVERY_RECORDED,
  /** The raising unit accepted a delivery in full or in part (REQ-PUR-016). */
  DEAL_DELIVERY_ACCEPTED,
  /** The raising unit rejected a delivery in full (REQ-PUR-016). */
  DEAL_DELIVERY_REJECTED,
  /** A delegate closed the delivery of a deal (REQ-PUR-015). */
  DEAL_DELIVERY_CLOSED,
  /** A delegate recorded the settlement figures of a deal (REQ-PUR-017). */
  DEAL_SETTLEMENT_RECORDED,
  /** A deal was settled and its remainder returned (REQ-PUR-017). */
  DEAL_SETTLED,
  /** A deal ended with money out and no goods accepted (REQ-PUR-017). */
  DEAL_FAILED,
  /** A partner was created (REQ-PUR-004). */
  PARTNER_CREATED,
  /** A partner was edited (REQ-PUR-004). */
  PARTNER_UPDATED,
  /** A partner was blocked (REQ-PUR-004). */
  PARTNER_BLOCKED,
  /** A partner was unblocked (REQ-PUR-004). */
  PARTNER_UNBLOCKED,
  /** An individual partner was erased on request (REQ-PUR-006). */
  PARTNER_ERASED,
  /** A member was appointed Handelsbeauftragter (REQ-PUR-003). */
  DELEGATE_APPOINTED,
  /** An appointment was revoked (REQ-PUR-003). */
  DELEGATE_REVOKED,
  /** A delegate's monthly limit changed (REQ-PUR-003). */
  DELEGATE_LIMIT_CHANGED,
  /** Purchasing was paused, globally or for one unit (REQ-PUR-019). */
  PURCHASING_PAUSED,
  /** Purchasing was resumed (REQ-PUR-019). */
  PURCHASING_RESUMED,
  /** The purchasing settings or the feature switch changed (REQ-PUR-002). */
  PURCHASING_SETTINGS_CHANGED,
  /** The risk-class table changed (REQ-PUR-011). */
  RISK_CLASSES_CHANGED,
  /** The Ankauf audit log was exported (REQ-AUDIT-004). */
  PURCHASING_AUDIT_EXPORTED,
  /** The Ankauf audit log was purged (REQ-AUDIT-004). */
  PURCHASING_AUDIT_PURGED;

  /**
   * Returns {@link AuditDomain#PURCHASING}, the area every type of this enum belongs to.
   *
   * @return {@link AuditDomain#PURCHASING}
   */
  @Override
  public @NotNull AuditDomain domain() {
    return AuditDomain.PURCHASING;
  }
}
