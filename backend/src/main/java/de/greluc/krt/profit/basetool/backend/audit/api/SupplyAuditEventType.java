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
 * The audit event types of Bedarf &amp; Spenden, the needs and donations ({@link
 * AuditDomain#SUPPLY}, REQ-AUDIT-001); each is stored under its constant name.
 */
public enum SupplyAuditEventType implements AuditEventType {
  /** A supply need or donation was linked to the surviving catalogue item or material. */
  SUPPLY_CATALOGUE_REASSIGNED,
  /** A unit raised a need (REQ-SUP-003). */
  NEED_RAISED,
  /** A need's amount, priority, purchasable flag or job-order link changed (REQ-SUP-003). */
  NEED_UPDATED,
  /** A need was paused (REQ-SUP-005). */
  NEED_PAUSED,
  /** A paused need was opened again (REQ-SUP-005). */
  NEED_RESUMED,
  /** A need was withdrawn (REQ-SUP-005). */
  NEED_WITHDRAWN,
  /** A need reached its amount and was fulfilled (REQ-SUP-005). */
  NEED_FULFILLED,
  /** A member pledged a donation (REQ-SUP-007). */
  DONATION_PLEDGED,
  /** A receiving unit confirmed a donation, in full or in part (REQ-SUP-009). */
  DONATION_RECEIVED,
  /** A receiving unit declined a pledge (REQ-SUP-010). */
  DONATION_DECLINED,
  /** A donor withdrew a pledge (REQ-SUP-010). */
  DONATION_WITHDRAWN,
  /**
   * A patch change wiped the stock pledges were earmarked on, and the pledges were withdrawn — one
   * summary event per trigger with the count; the subject is the patch change (REQ-PATCH-017).
   */
  DONATIONS_WITHDRAWN_BY_PATCH,
  /** A receiving unit recorded a donation it already received (REQ-SUP-011). */
  DONATION_RECORDED,
  /** An admin changed what an org unit does in the supply module (REQ-SUP-002). */
  SUPPLY_UNIT_SETTING_CHANGED,
  /** An admin switched the supply surface on or off or changed the governing Bereich. */
  SUPPLY_SETTINGS_CHANGED,
  /** The supply audit log was exported as a PDF or JSON for a period. */
  SUPPLY_AUDIT_EXPORTED,
  /** Supply audit rows older than an admin-chosen cutoff were purged. */
  SUPPLY_AUDIT_PURGED;

  /**
   * Returns {@link AuditDomain#SUPPLY}, the area every type of this enum belongs to.
   *
   * @return {@link AuditDomain#SUPPLY}
   */
  @Override
  public @NotNull AuditDomain domain() {
    return AuditDomain.SUPPLY;
  }
}
