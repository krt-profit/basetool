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
 * The audit event types of Mein Inventar, the per-user personal stash ({@link
 * AuditDomain#PERSONAL_INVENTORY}, REQ-AUDIT-001); each is stored under its constant name.
 */
public enum PersonalInventoryAuditEventType implements AuditEventType {
  /** A personal inventory item was created (admin-on-behalf sets the target user). */
  PERSONAL_INVENTORY_CREATED,
  /** A personal inventory item was updated. */
  PERSONAL_INVENTORY_UPDATED,
  /** A personal inventory item was deleted. */
  PERSONAL_INVENTORY_DELETED,
  /**
   * A deleted user's "Mein Inventar" and personal blueprints were purged with the account
   * (REQ-DATA-008). Summary event carrying the two affected-row counts.
   */
  PERSONAL_DATA_PURGED_ON_USER_DELETION,
  /** The personal-inventory audit log was exported as a PDF or JSON for a period. */
  PERSONAL_INVENTORY_AUDIT_EXPORTED,
  /** Personal-inventory audit rows older than an admin-chosen cutoff were purged (retention). */
  PERSONAL_INVENTORY_AUDIT_PURGED;

  /**
   * Returns {@link AuditDomain#PERSONAL_INVENTORY}, the area every type of this enum belongs to.
   *
   * @return {@link AuditDomain#PERSONAL_INVENTORY}
   */
  @Override
  public @NotNull AuditDomain domain() {
    return AuditDomain.PERSONAL_INVENTORY;
  }
}
