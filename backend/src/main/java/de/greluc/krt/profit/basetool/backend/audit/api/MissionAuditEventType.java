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
 * The audit event types of Missionen, the missions and their templates ({@link
 * AuditDomain#MISSION}, REQ-AUDIT-001); each is stored under its constant name.
 */
public enum MissionAuditEventType implements AuditEventType {
  /** A mission or template unit was linked to the ship type its own was merged into. */
  MISSION_CATALOGUE_REASSIGNED,
  /** A mission (or sub-mission) was created. */
  MISSION_CREATED,
  /** A mission's core / schedule / flags metadata was edited (details name the section). */
  MISSION_UPDATED,
  /** A mission was hard-deleted (its inventory/refinery links are detached, not deleted). */
  MISSION_DELETED,
  /** An org unit's mission template was created. */
  MISSION_TEMPLATE_CREATED,
  /** An org unit's mission template was edited. */
  MISSION_TEMPLATE_UPDATED,
  /** An org unit's mission template was deleted. */
  MISSION_TEMPLATE_DELETED,
  /** A participant (registered user or guest) joined or was added to a mission. */
  MISSION_PARTICIPANT_ADDED,
  /** A participant was removed from a mission. */
  MISSION_PARTICIPANT_REMOVED,
  /** A participant's attributes (job type, times, org units, payout preference) were edited. */
  MISSION_PARTICIPANT_UPDATED,
  /** A participant was checked in (start time stamped). */
  MISSION_PARTICIPANT_CHECKED_IN,
  /** A participant was checked out (end time stamped). */
  MISSION_PARTICIPANT_CHECKED_OUT,
  /** A unit (ship/team) was added to a mission. */
  MISSION_UNIT_ADDED,
  /** A mission unit was edited. */
  MISSION_UNIT_UPDATED,
  /** The owner of a unit's ship chose its loadout for the mission or took the choice back. */
  MISSION_UNIT_LOADOUT_CHOSEN,
  /** A mission unit was removed. */
  MISSION_UNIT_REMOVED,
  /** A participant was assigned as crew to a mission unit. */
  MISSION_CREW_ADDED,
  /** A crew assignment's roles were edited. */
  MISSION_CREW_UPDATED,
  /** A crew assignment was removed from a mission unit. */
  MISSION_CREW_REMOVED,
  /** A mission radio frequency was created or updated. */
  MISSION_FREQUENCY_CHANGED,
  /** A mission radio frequency was removed. */
  MISSION_FREQUENCY_REMOVED,
  /** A mission's owner was changed. */
  MISSION_OWNER_CHANGED,
  /** A mission's owning org unit (Staffel/SK/Bereich/OL, or ownerless) was reassigned. */
  MISSION_OWNING_ORG_UNIT_CHANGED,
  /** A mission's party lead (Veranstaltungsleiter) was set or cleared. */
  MISSION_PARTY_LEAD_CHANGED,
  /** A co-manager was added to a mission. */
  MISSION_MANAGER_ADDED,
  /** A co-manager was removed from a mission. */
  MISSION_MANAGER_REMOVED,
  /** A mission finance entry (income/expense) was created. */
  MISSION_FINANCE_ENTRY_CREATED,
  /** A mission finance entry was edited. */
  MISSION_FINANCE_ENTRY_UPDATED,
  /** A mission finance entry was deleted. */
  MISSION_FINANCE_ENTRY_DELETED,
  /** An Ablauf (procedure) step was added to a mission. */
  MISSION_STEP_ADDED,
  /** An Ablauf step's title or time/place hint was edited. */
  MISSION_STEP_UPDATED,
  /** An Ablauf step was removed from a mission. */
  MISSION_STEP_REMOVED,
  /** A mission's Ablauf steps were reordered (one event per reorder action). */
  MISSION_STEP_REORDERED,
  /** An Ablauf step's shared done flag was toggled on or off. */
  MISSION_STEP_DONE_CHANGED,
  /** A goal (Ziel) was added to a mission. */
  MISSION_OBJECTIVE_ADDED,
  /** A mission goal's text or classification was edited. */
  MISSION_OBJECTIVE_UPDATED,
  /** A goal was removed from a mission. */
  MISSION_OBJECTIVE_REMOVED,
  /** A mission's goals were reordered (one event per reorder action). */
  MISSION_OBJECTIVE_REORDERED,
  /** A trade route was pulled into a mission (REQ-TRADE-172). */
  MISSION_ROUTE_ADDED,
  /** A mission route's name or note was edited. */
  MISSION_ROUTE_LABEL_CHANGED,
  /** A mission route's stored plan changed (details name the cause). */
  MISSION_ROUTE_PLAN_UPDATED,
  /** A mission route's fleet or one of its fleet entries changed. */
  MISSION_ROUTE_FLEET_CHANGED,
  /** A mission's routes were reordered (one event per reorder action). */
  MISSION_ROUTES_REORDERED,
  /** A route was removed from a mission. */
  MISSION_ROUTE_REMOVED,
  /** A mission flight started (REQ-TRADE-173). */
  MISSION_FLIGHT_STARTED,
  /** A mission flight's position moved. */
  MISSION_FLIGHT_POSITION_STEPPED,
  /** A loading job of a mission flight was ticked, changed or unticked. */
  MISSION_FLIGHT_LOADING_JOB_CHANGED,
  /** A sold-out or no-demand mark was set in a mission flight. */
  MISSION_FLIGHT_MARK_SET,
  /** A sold-out or no-demand mark was cleared in a mission flight. */
  MISSION_FLIGHT_MARK_CLEARED,
  /** An edit was applied to a mission flight's remaining route. */
  MISSION_FLIGHT_EDIT_APPLIED,
  /** An edit of a mission flight was undone. */
  MISSION_FLIGHT_EDIT_UNDONE,
  /** An undone edit of a mission flight was applied again. */
  MISSION_FLIGHT_EDIT_REDONE,
  /** A mission flight ended (details name the outcome). */
  MISSION_FLIGHT_ENDED,
  /** The mission audit log was exported as a PDF or JSON for a period. */
  MISSION_AUDIT_EXPORTED,
  /** Mission audit rows older than an admin-chosen cutoff were purged (retention). */
  MISSION_AUDIT_PURGED;

  /**
   * Returns {@link AuditDomain#MISSION}, the area every type of this enum belongs to.
   *
   * @return {@link AuditDomain#MISSION}
   */
  @Override
  public @NotNull AuditDomain domain() {
    return AuditDomain.MISSION;
  }
}
