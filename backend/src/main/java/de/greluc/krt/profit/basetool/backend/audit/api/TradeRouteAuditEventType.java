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
 * The audit event types of the trade routes ({@link AuditDomain#TRADE_ROUTE}, REQ-AUDIT-001,
 * REQ-TRADE-170); each is stored under its constant name. A route's subject label is its stop
 * sequence, never its name (REQ-TRADE-171).
 */
public enum TradeRouteAuditEventType implements AuditEventType {
  /** A member saved a route; the details carry the stop and ship counts and the version. */
  SAVED_ROUTE_CREATED,
  /** A saved route got another name or note; the details name neither. */
  SAVED_ROUTE_LABEL_CHANGED,
  /** A saved route got another content; the details carry the counts and the version written. */
  SAVED_ROUTE_CONTENT_REPLACED,
  /** A saved route was deleted. */
  SAVED_ROUTE_DELETED,
  /** A member shared a route; the details never carry the share code. */
  SHARED_ROUTE_CREATED,
  /** A shared route was revoked; the details carry the cause when it was not the member. */
  SHARED_ROUTE_REVOKED,
  /** A route was added to an org unit's list; the details carry the owning unit's kind and id. */
  UNIT_ROUTE_CREATED,
  /** A unit route got another name or note; the details name neither. */
  UNIT_ROUTE_LABEL_CHANGED,
  /** A unit route got another content; the details carry the counts and the version written. */
  UNIT_ROUTE_CONTENT_REPLACED,
  /** A unit route was deleted. */
  UNIT_ROUTE_DELETED,
  /** An admin switched the route tool on or off; the details carry both states. */
  TRADE_ROUTE_SETTINGS_CHANGED,
  /**
   * An admin removed the ratings of one object on one scale; the subject is the object with its
   * catalogue name, the details carry the scale and the number removed (REQ-TRADE-120).
   */
  STOP_RATINGS_RESET,
  /**
   * The daily cleanup deleted ended ratings; the actor is the system, the details carry the counts
   * by age and by patch change (REQ-TRADE-123).
   */
  STOP_RATING_CLEANUP_FINISHED,
  /**
   * An account's deletion removed its saved and shared routes and its name from unit routes; one
   * summary per account with the counts.
   */
  TRADE_ROUTES_PURGED_ON_USER_DELETION,
  /** The trade-route audit log was exported (REQ-AUDIT-003). */
  TRADE_ROUTE_AUDIT_EXPORTED,
  /** The trade-route audit log was purged (REQ-AUDIT-004). */
  TRADE_ROUTE_AUDIT_PURGED;

  /**
   * Returns {@link AuditDomain#TRADE_ROUTE}, the area every type of this enum belongs to.
   *
   * @return {@link AuditDomain#TRADE_ROUTE}
   */
  @Override
  public @NotNull AuditDomain domain() {
    return AuditDomain.TRADE_ROUTE;
  }
}
