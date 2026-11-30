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
 * The audit event types of Patchwechsel, the patch changes ({@link AuditDomain#PATCH_CHANGE},
 * REQ-AUDIT-001); each is stored under its constant name.
 */
public enum PatchChangeAuditEventType implements AuditEventType {
  /**
   * An admin triggered a patch change; the subject is the patch change with its label, the details
   * carry the kind, the live time, the options and the counts (REQ-PATCH-009).
   */
  PATCH_CHANGE_TRIGGERED,
  /** An admin corrected a patch change's label; the details carry the old and the new label. */
  PATCH_CHANGE_LABEL_CORRECTED,
  /**
   * An admin ended a home-location phase early; the subject is the patch change with its label, the
   * details carry how many members were still pending (REQ-PATCH-027).
   */
  PATCH_CHANGE_PHASE_ENDED,
  /**
   * A member relocated after the home-location choice; the subject and the target are the member,
   * the details carry the patch change, the location, the moved row and ship counts and who chose
   * (REQ-PATCH-027).
   */
  PATCH_CHANGE_RELOCATED,
  /**
   * A member's profile setting "my home location" changed; the subject and the target are the
   * member, the details carry the location and whether the member or a relocation set it
   * (REQ-PATCH-032).
   */
  HOME_LOCATION_PREFERENCE_SET,
  /** The patch-change audit log was exported (REQ-AUDIT-003). */
  PATCH_CHANGE_AUDIT_EXPORTED,
  /** The patch-change audit log was purged (REQ-AUDIT-004). */
  PATCH_CHANGE_AUDIT_PURGED;

  /**
   * Returns {@link AuditDomain#PATCH_CHANGE}, the area every type of this enum belongs to.
   *
   * @return {@link AuditDomain#PATCH_CHANGE}
   */
  @Override
  public @NotNull AuditDomain domain() {
    return AuditDomain.PATCH_CHANGE;
  }
}
