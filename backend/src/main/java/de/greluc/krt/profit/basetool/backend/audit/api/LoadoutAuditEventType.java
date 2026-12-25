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
 * The audit event types of the loadouts of hangar ships ({@link AuditDomain#LOADOUT},
 * REQ-AUDIT-001, REQ-LOADOUT-045); each is stored under its constant name.
 *
 * <p>The details never carry a loadout's name, its Erkul link or anything it holds.
 */
public enum LoadoutAuditEventType implements AuditEventType {
  /**
   * A loadout was created; the subject is the loadout labelled by its ship type, the target user
   * its owner, the details say whether it was created empty or copied and how many slots it sets.
   */
  LOADOUT_CREATED,
  /**
   * A loadout was deleted; the details carry how many slots it set and whether it was shared, which
   * ends the share.
   */
  LOADOUT_DELETED,
  /** A loadout's name or Erkul link changed; the details say which of the two. */
  LOADOUT_LABEL_CHANGED,
  /**
   * A save changed a loadout's slots or paint; one row per save, whose details carry how many slots
   * were set, emptied and reset, whether the paint changed and the counter written.
   */
  LOADOUT_EQUIPMENT_CHANGED,
  /**
   * The member marked a loadout active or cleared the mark; the subject is the loadout that holds
   * the mark or held it last, the details say which of the two happened.
   */
  LOADOUT_ACTIVE_CHANGED,
  /**
   * A patch change cleared the active marks set before its live time (REQ-LOADOUT-023); one summary
   * whose subject is the patch change, with the ships and members affected.
   */
  LOADOUT_ACTIVE_CLEARED_BY_PATCH,
  /** The owner shared a loadout by code (REQ-LOADOUT-037); the row never names the code. */
  LOADOUT_SHARED,
  /**
   * The share of a loadout ended while the loadout stays; the details say who ended it, the owner,
   * an administrator or a sharing ban.
   */
  LOADOUT_SHARE_ENDED,
  /**
   * An administrator closed the open reports on a loadout or on a value of the calculator
   * (REQ-LOADOUT-041, REQ-LCALC-010); the details carry their kind, the outcome, their number and
   * the reported value, never a reporter or a text.
   */
  LOADOUT_REPORTS_CLOSED,
  /** The daily cleanup deleted closed reports (REQ-LOADOUT-049); the details carry their number. */
  LOADOUT_REPORT_CLEANUP_FINISHED,
  /**
   * An administrator banned a member from sharing by code (REQ-LOADOUT-042); the subject and target
   * are the member, the details carry how many loadout and route shares ended.
   */
  SHARING_BAN_SET,
  /** An administrator lifted a member's sharing ban; the subject and target are the member. */
  SHARING_BAN_LIFTED,
  /**
   * An account's deletion removed the member's loadouts with their ships; one summary, the details
   * carry the numbers of loadouts and of shares.
   */
  LOADOUTS_PURGED_ON_USER_DELETION,
  /** The loadout audit log was exported (REQ-AUDIT-003). */
  LOADOUT_AUDIT_EXPORTED,
  /** The loadout audit log was purged (REQ-AUDIT-004). */
  LOADOUT_AUDIT_PURGED;

  /**
   * Returns {@link AuditDomain#LOADOUT}, the area every type of this enum belongs to.
   *
   * @return {@link AuditDomain#LOADOUT}
   */
  @Override
  public @NotNull AuditDomain domain() {
    return AuditDomain.LOADOUT;
  }
}
