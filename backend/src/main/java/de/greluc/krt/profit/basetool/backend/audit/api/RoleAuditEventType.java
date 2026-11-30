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
 * The audit event types of Rollen &amp; Mitglieder, the org units, memberships and roles ({@link
 * AuditDomain#ROLE}, REQ-AUDIT-001); each is stored under its constant name.
 */
public enum RoleAuditEventType implements AuditEventType {
  /** A user was added as a member of an org unit (Staffel / Spezialkommando). */
  MEMBERSHIP_GRANTED,
  /** A user's membership of an org unit was removed (incl. a Staffel move's old row). */
  MEMBERSHIP_REVOKED,
  /** A leadership rank was assigned to a membership that previously held none. */
  ROLE_GRANTED,
  /** A membership's existing leadership rank was changed to a different rank. */
  ROLE_CHANGED,
  /** A membership's leadership rank was revoked (back to a plain member, or the row deleted). */
  ROLE_REVOKED,
  /** The Logistician / Mission-Manager capability flags on a membership were changed. */
  CAPABILITY_FLAGS_CHANGED,
  /**
   * An admin replaced the permission set of a role in the local role catalog (REQ-AUDIT-001). The
   * subject is the role's {@code code}; the details carry the added and removed permission names.
   */
  ROLE_PERMISSIONS_CHANGED,
  /** A role description was edited; details contain only its new section version. */
  ROLE_DESCRIPTION_CHANGED,
  /**
   * An admin changed a member's numeric member rank (1–20). The subject and the target are the
   * member; the details carry only the {@code from} and {@code to} ranks.
   */
  MEMBER_RANK_CHANGED,
  /**
   * One of the four application roles was assigned to a member in the Basetool (REQ-SEC-088). The
   * subject and the target are the member; the details carry the {@code role} code and, for the
   * login-time grant, {@code source=bootstrap}.
   */
  USER_ROLE_ASSIGNED,
  /**
   * One of the four application roles was withdrawn from a member in the Basetool (REQ-SEC-088).
   * The subject and the target are the member; the details carry the {@code role} code.
   */
  USER_ROLE_WITHDRAWN,
  /** A Kommandogruppe was created within a squadron. */
  KOMMANDO_GROUP_CREATED,
  /** A Kommandogruppe was renamed or reordered. */
  KOMMANDO_GROUP_UPDATED,
  /** A Kommandogruppe was deleted (its squadron-rank member links are cleared first). */
  KOMMANDO_GROUP_DELETED,
  /** An org unit (Staffel, SK, Bereich or Organisationsleitung) was created. */
  ORG_UNIT_CREATED,
  /** An org unit's name, shorthand or description changed; the details name the fields. */
  ORG_UNIT_UPDATED,
  /** An org unit was soft-deleted. */
  ORG_UNIT_DEACTIVATED,
  /** A soft-deleted org unit was reactivated. */
  ORG_UNIT_REACTIVATED,
  /** An org unit's Job-Order processor eligibility flag was flipped. */
  ORG_UNIT_PROFIT_ELIGIBILITY_CHANGED,
  /** An org unit's parent edge in the hierarchy was set, moved or cleared. */
  ORG_UNIT_PARENT_CHANGED,
  /**
   * An admin hard-deleted a user account (REQ-DATA-008). Marker event naming the removed account
   * and summarising what went with it, so the per-area purge events can be correlated to one
   * deletion.
   */
  USER_DELETED,
  /**
   * An admin merged two accounts of one member, moving everything the source owned onto the target
   * (REQ-SEC-045, ADR-0142). The payload carries both account ids and per-table row counts, never
   * the callsign; rows attributing past acts stay on the source.
   */
  USER_MERGED,
  /**
   * A member raised an Art. 17 erasure request on their own profile (REQ-SEC-061). The details
   * carry only the {@code eraseHistoryRequested} flag.
   */
  ACCOUNT_DELETION_REQUESTED,
  /** A member withdrew their own pending erasure request before it was decided (REQ-SEC-061). */
  ACCOUNT_DELETION_REQUEST_WITHDRAWN,
  /**
   * An admin refused a member's erasure request (REQ-SEC-061). The reasoning is recorded on the
   * request row, where Art. 12(4) obliges the controller to be able to tell the requester why —
   * <b>not</b> in the details payload, which carries no user free text (REQ-AUDIT-001).
   */
  ACCOUNT_DELETION_REQUEST_DECLINED,
  /**
   * An admin carried out a member's erasure request (REQ-SEC-061). Written before the delete in the
   * same transaction; the payload carries the request id plus the requested and granted flags.
   */
  ACCOUNT_DELETION_REQUEST_EXECUTED,
  /**
   * An erasure's local half committed but the Keycloak account could not be deleted (REQ-SEC-061).
   *
   * <p>Written in its own transaction after the commit, with {@code target_user_id} {@code null}
   * and the deleted account's id in {@code subject_id}. The payload carries the request id and the
   * exception's class name, never its message.
   */
  ACCOUNT_DELETION_KEYCLOAK_DELETE_FAILED,
  /**
   * An admin anonymised a member's surviving handle snapshots across the audit trails, bank
   * history, booking requests and handover recipients (REQ-SEC-062). Written after the update; the
   * details carry per-column row counts, never the removed handle.
   */
  HANDLE_SNAPSHOTS_ANONYMISED,
  /**
   * The daily name retention removed names and free texts past three years (REQ-DATA-047). Written
   * only when a row changed; the details carry the cutoff and per-area row counts, never a text.
   */
  NAME_RETENTION_APPLIED,
  /**
   * The erasure register's daily pass deleted an account row or a Keycloak user of a deleted
   * account again, or let register entries expire (REQ-DATA-048); written only when something
   * changed, the details carry counts and the cutoff, never an id.
   */
  ERASURE_REGISTER_APPLIED,
  /**
   * An admin ran the Personensuche for a name (REQ-SEC-060); the one read recorded in this trail.
   * The payload carries the term's length, the hit count and whether the result was capped, never
   * the term itself.
   */
  PERSON_SEARCH_PERFORMED,
  /**
   * A member exported their own data under Art. 15 / Art. 20, or an admin exported another
   * account's (REQ-SEC-058). Recorded because a data export is a read of everything the system
   * holds about a person and the one operation whose misuse would otherwise leave no trace; the
   * details payload carries the format and the section count, never the content.
   */
  PERSONAL_DATA_EXPORTED,
  /** The role &amp; membership audit log was exported as a PDF or JSON for a period. */
  ROLE_AUDIT_EXPORTED,
  /** Role &amp; membership audit rows older than an admin-chosen cutoff were purged (retention). */
  ROLE_AUDIT_PURGED;

  /**
   * Returns {@link AuditDomain#ROLE}, the area every type of this enum belongs to.
   *
   * @return {@link AuditDomain#ROLE}
   */
  @Override
  public @NotNull AuditDomain domain() {
    return AuditDomain.ROLE;
  }
}
