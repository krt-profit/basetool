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
 * The audit event types of Blueprints, the members' and the default blueprints ({@link
 * AuditDomain#BLUEPRINT}, REQ-AUDIT-001); each is stored under its constant name.
 */
public enum BlueprintAuditEventType implements AuditEventType {
  /** An owned, default or aliased blueprint was linked to the surviving catalogue item. */
  BLUEPRINT_CATALOGUE_REASSIGNED,
  /** A blueprint was added to a member's set, by the member or by an admin. */
  BLUEPRINT_ADDED,
  /** Several blueprints were added to a member's set in one request. */
  BLUEPRINT_BATCH_ADDED,
  /** An owned blueprint's acquisition date or note was edited. */
  BLUEPRINT_UPDATED,
  /** An owned blueprint was removed. */
  BLUEPRINT_REMOVED,
  /** A member removed every removable blueprint of their own set (REQ-INV-023). */
  BLUEPRINT_ALL_REMOVED,
  /** A blueprint export was imported into a member's set (REQ-INV-049). */
  BLUEPRINT_IMPORTED,
  /** A reviewer published a proposed blueprint alias for all importers. */
  BLUEPRINT_ALIAS_APPROVED,
  /** A reviewer declined to publish a proposed blueprint alias. */
  BLUEPRINT_ALIAS_REJECTED,
  /** A reviewer published a blueprint alias with a different target product. */
  BLUEPRINT_ALIAS_RETARGETED,
  /** A member turned global blueprint sharing on or off (REQ-INV-018). */
  BLUEPRINT_SHARING_CHANGED,
  /** An admin removed every removable blueprint of every member (REQ-INV-024). */
  BLUEPRINT_PURGED_ALL_USERS,
  /** A product joined the default blueprint set (REQ-INV-017). */
  BLUEPRINT_DEFAULT_ADDED,
  /** A product left the default blueprint set (REQ-INV-017). */
  BLUEPRINT_DEFAULT_REMOVED,
  /** Default blueprints were granted to members who lacked them; one event per provisioning run. */
  BLUEPRINT_DEFAULTS_GRANTED,
  /** The blueprint audit log was exported as a PDF or JSON for a period. */
  BLUEPRINT_AUDIT_EXPORTED,
  /** Blueprint audit rows older than an admin-chosen cutoff were purged (retention). */
  BLUEPRINT_AUDIT_PURGED,
  /**
   * A P4K run moved blueprint product name keys onto their produced items' GUID keys; one event per
   * run (REQ-INV-070).
   */
  BLUEPRINT_PRODUCT_KEYS_UPGRADED,
  /**
   * A member's fallback blueprint row merged into the GUID row of the same product (REQ-INV-070).
   */
  BLUEPRINT_PRODUCT_MERGED;

  /**
   * Returns {@link AuditDomain#BLUEPRINT}, the area every type of this enum belongs to.
   *
   * @return {@link AuditDomain#BLUEPRINT}
   */
  @Override
  public @NotNull AuditDomain domain() {
    return AuditDomain.BLUEPRINT;
  }
}
