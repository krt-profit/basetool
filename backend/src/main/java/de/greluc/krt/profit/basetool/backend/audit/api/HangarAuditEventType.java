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
 * The audit event types of Hangar, the members' ships ({@link AuditDomain#HANGAR}, REQ-AUDIT-001);
 * each is stored under its constant name.
 */
public enum HangarAuditEventType implements AuditEventType {
  /** A hangar ship was linked to the ship type its own was merged into. */
  HANGAR_SHIP_CATALOGUE_REASSIGNED,
  /** A ship was added to a hangar, by its owner or by an admin. */
  HANGAR_SHIP_CREATED,
  /** A ship's type, name, insurance, fitted flag, location or origin was edited. */
  HANGAR_SHIP_UPDATED,
  /** A ship's owning org unit was changed after creation (REQ-HANGAR-009). */
  HANGAR_SHIP_ORG_UNIT_CHANGED,
  /** The owning org unit of a selection of ships was changed in one action (REQ-HANGAR-010). */
  HANGAR_SHIPS_BULK_ORG_UNIT_CHANGED,
  /** The origin of a selection of ships was changed in one action (REQ-HANGAR-018). */
  HANGAR_SHIPS_BULK_ORIGIN_CHANGED,
  /** A ship was deleted; mission units it crewed were detached first. */
  HANGAR_SHIP_DELETED,
  /** A member emptied their own hangar in one go. */
  HANGAR_EMPTIED,
  /**
   * A patch change deleted the in-game ships created before its live time — one summary event per
   * trigger with the ships and owners; the subject is the patch change (REQ-PATCH-017).
   */
  HANGAR_SHIPS_WIPED_BY_PATCH,
  /** A hangar or Fleetview export was imported and created ships. */
  HANGAR_IMPORTED,
  /** The fitted flag was cleared on every ship in the caller's scope. */
  HANGAR_FITTED_RESET,
  /** A member set one home location on every ship they own. */
  HANGAR_HOME_LOCATION_SET,
  /** A reconcile changed a member's loaners; target the member (REQ-HANGAR-036). */
  HANGAR_LOANERS_RECONCILED,
  /** A loaner type was hidden or shown; subject the type, target the member (REQ-HANGAR-044). */
  HANGAR_LOANER_VISIBILITY_CHANGED,
  /** A selection of loaners was hidden or shown; target the member (REQ-HANGAR-044). */
  HANGAR_LOANERS_BULK_VISIBILITY_CHANGED,
  /** The hangar audit log was exported as a PDF or JSON for a period. */
  HANGAR_AUDIT_EXPORTED,
  /** Hangar audit rows older than an admin-chosen cutoff were purged (retention). */
  HANGAR_AUDIT_PURGED;

  /**
   * Returns {@link AuditDomain#HANGAR}, the area every type of this enum belongs to.
   *
   * @return {@link AuditDomain#HANGAR}
   */
  @Override
  public @NotNull AuditDomain domain() {
    return AuditDomain.HANGAR;
  }
}
