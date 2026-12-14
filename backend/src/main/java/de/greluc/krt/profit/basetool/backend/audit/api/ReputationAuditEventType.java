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
 * The audit event types of Ruf, the standings members record ({@link AuditDomain#REPUTATION},
 * REQ-AUDIT-001, REQ-REP-004); each is stored under its constant name.
 */
public enum ReputationAuditEventType implements AuditEventType {
  /**
   * A member's standing in a scope was set or changed; the target user is the member, the details
   * carry the catalogue row ids of the faction, the scope, the standing and the previous standing.
   */
  REPUTATION_STANDING_SET,
  /** A member's standing in a scope was cleared; the details carry the catalogue row ids. */
  REPUTATION_STANDING_CLEARED,
  /**
   * A member showed or stopped showing their standings to every org unit (REQ-REP-008); the target
   * user is the member, the details carry the new value.
   */
  REPUTATION_SHARING_CHANGED,
  /**
   * A patch change cleared every standing stored before its live time (REQ-PATCH-019); the subject
   * is the patch change with its label, the details carry the counts and the patch change's id.
   */
  REPUTATION_STANDINGS_RESET_BY_PATCH,
  /** The reputation audit log was exported (REQ-AUDIT-003). */
  REPUTATION_AUDIT_EXPORTED,
  /** The reputation audit log was purged (REQ-AUDIT-004). */
  REPUTATION_AUDIT_PURGED;

  /**
   * Returns {@link AuditDomain#REPUTATION}, the area every type of this enum belongs to.
   *
   * @return {@link AuditDomain#REPUTATION}
   */
  @Override
  public @NotNull AuditDomain domain() {
    return AuditDomain.REPUTATION;
  }
}
