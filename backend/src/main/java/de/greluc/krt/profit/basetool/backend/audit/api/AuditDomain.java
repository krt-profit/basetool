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

/**
 * The functional area an {@code AuditEvent} belongs to, keeping the per-area logs in the shared
 * {@code audit_event} table logically separate (REQ-AUDIT-001, ADR-0037). The bank trail is not a
 * value here; it has its own {@code bank_audit_event} table.
 */
public enum AuditDomain {

  /** Squadron warehouse stock — the {@code InventoryItem} aggregate (Lagerverwaltung). */
  INVENTORY,

  /** Job orders — the {@code JobOrder} aggregate and its claims/handovers (Auftragsverwaltung). */
  JOB_ORDER,

  /** Refinery orders and refinery reference data (Raffinerieverwaltung). */
  REFINERY,

  /** Per-user personal stash — the {@code PersonalInventoryItem} aggregate (Mein Inventar). */
  PERSONAL_INVENTORY,

  /**
   * Missions — the {@code Mission} aggregate and its participants/units/crew/finance (Missionen).
   */
  MISSION,

  /** Operations — the {@code Operation} aggregate and its payout toggles (Operationen). */
  OPERATION,

  /**
   * Org-unit role and membership management (Rollen &amp; Mitglieder): memberships, leadership
   * ranks and the Logistician / Mission-Manager capability flags.
   */
  ROLE,

  /**
   * Materialbörse, the material-exchange trade board (REQ-MARKET-001): offers, requests and
   * interest registrations. The subject is the offer and the anbieter the target; interested
   * members are recorded only as counts.
   */
  MARKET,

  /**
   * Personal hangar (Hangar): a member's own ships, the hangar import and the admin paths on
   * another member's hangar. The subject is the ship with its ship-type name as label, never the
   * free-text ship name; the owner is the target.
   */
  HANGAR,

  /**
   * Personal blueprints (Blueprints): a member's own blueprint set, its import and sharing opt-in,
   * the admin paths on another member's set, the default set and its provisioning. The subject is
   * the owned or default blueprint with its catalogue product name as label; the owner is the
   * target.
   */
  BLUEPRINT,

  /**
   * Connected applications (Verbundene Anwendungen): the third-party exchange client registry and
   * the global exchange switch (REQ-XCH-003). The subject is the registry client with its client id
   * as label.
   */
  CONNECTED_APPS,

  /**
   * Material supply (Bedarf &amp; Spenden): the needs of the raising units, the members' material
   * donations and the unit settings. The subject is the need or the donation with its catalogue
   * entry as label; the donor is the target.
   */
  SUPPLY,

  /**
   * Material purchasing (Ankauf): the trade deals with their tranches, deliveries and settlements,
   * the partners, the delegates and the purchasing settings. The subject is the deal, the partner
   * or the delegate; the details carry ids, enums and amounts, never a partner name or a note.
   */
  PURCHASING,

  /**
   * The catalogue admin area (Katalog, ADR-0346): master-data mutations, the manual sync-report
   * delete and the P4K import. The subject is the row or the P4K run or job, labelled by its
   * display name; there is no target user and the details carry no admin free text.
   */
  CATALOGUE,

  /**
   * Patch changes (Patchwechsel, REQ-PATCH-009): an admin's trigger and label correction. The
   * subject is the patch change labelled by its patch label; there is no target user and the
   * details carry enums, instants and counts only.
   */
  PATCH_CHANGE,

  /**
   * Ruf, the standings members record (REQ-REP-004): a member's or an admin's set and clear of a
   * standing. The subject is the standing row labelled by faction and scope; the target user is the
   * member and the details carry catalogue row ids only.
   */
  REPUTATION,

  /**
   * Trade routes (Handelsrouten, REQ-TRADE-170): saved, shared and unit routes, the tool switch and
   * the admin side of the stop ratings. The subject of a route is labelled by its stop sequence,
   * never by its name; the details carry ids, counts, enums and versions only.
   */
  TRADE_ROUTE,

  /**
   * Loadouts of hangar ships (Loadouts, REQ-LOADOUT-045): a member's own loadouts. The subject is
   * the loadout labelled by its ship type, the target user is its owner; the details never carry
   * its name, its Erkul link or a part.
   */
  LOADOUT
}
