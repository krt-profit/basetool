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
 * The audit event types of Verbundene Anwendungen, the exchange clients ({@link
 * AuditDomain#CONNECTED_APPS}, REQ-AUDIT-001); each is stored under its constant name.
 */
public enum ConnectedAppsAuditEventType implements AuditEventType {
  /** An exchange client was registered (REQ-XCH-003). */
  EXCHANGE_CLIENT_CREATED,
  /** A registry client's fields or capabilities changed; the details name what changed. */
  EXCHANGE_CLIENT_UPDATED,
  /** A registry client was suspended. */
  EXCHANGE_CLIENT_SUSPENDED,
  /** A suspended registry client was activated again. */
  EXCHANGE_CLIENT_ACTIVATED,
  /** The global exchange switch was turned on or off. */
  EXCHANGE_SWITCH_CHANGED,
  /** The bank switch of the exchange was turned on or off; the details carry the new state. */
  BANK_EXCHANGE_SWITCH_CHANGED,
  /**
   * The job-order family switch or the job-order writes switch of the exchange was turned on or
   * off; the details carry the switch and its new state (REQ-OXCH-009).
   */
  JOB_ORDER_EXCHANGE_SWITCH_CHANGED,
  /** A member disconnected a whole exchange client from their account (REQ-XCH-008). */
  EXCHANGE_CLIENT_DISCONNECTED,
  /** A member disconnected one installation of an exchange client (REQ-XCH-008). */
  EXCHANGE_INSTALLATION_DISCONNECTED,
  /**
   * A departed member's exchange access was ended: revocations for every client, consents removed,
   * sessions ended (REQ-XCH-008).
   */
  EXCHANGE_MEMBER_DEPARTED,
  /**
   * A client's writes to one member's entries were undone since a point in time, by the member
   * (REQ-XCH-022) or within an admin's bulk undo (REQ-XCH-034).
   */
  EXCHANGE_CHANGES_UNDONE,
  /** The member confirmed a change set the mass-change guard held back (REQ-XCH-021). */
  EXCHANGE_MASS_CHANGE_CONFIRMED,
  /** An admin started undoing a client's writes for every member (REQ-XCH-034). */
  EXCHANGE_BULK_UNDO_STARTED,
  /** An admin's bulk undo of a client ended, completed or failed (REQ-XCH-034). */
  EXCHANGE_BULK_UNDO_FINISHED,
  /**
   * The nightly retention sweep deleted disconnected installations and client revocations past
   * their retention; the details carry only the counts (REQ-XCH-035).
   */
  EXCHANGE_CONNECTIONS_PURGED,
  /** A member turned the withholding of their name from connected applications on or off. */
  EXCHANGE_NAME_WITHHOLDING_CHANGED,
  /** The connected-applications audit log was exported as a PDF or JSON for a period. */
  CONNECTED_APPS_AUDIT_EXPORTED,
  /** Connected-applications audit rows older than an admin-chosen cutoff were purged. */
  CONNECTED_APPS_AUDIT_PURGED;

  /**
   * Returns {@link AuditDomain#CONNECTED_APPS}, the area every type of this enum belongs to.
   *
   * @return {@link AuditDomain#CONNECTED_APPS}
   */
  @Override
  public @NotNull AuditDomain domain() {
    return AuditDomain.CONNECTED_APPS;
  }
}
