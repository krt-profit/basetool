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

package de.greluc.krt.profit.basetool.backend.mission.api;

/** Whose loadouts a reader of a mission may see (REQ-LOADOUT-033, REQ-TRADE-104). */
public enum LoadoutReach {
  /** Every loadout, for an admin who may manage the mission. */
  EVERY,
  /**
   * Those of the ships the mission's units carry while the owner is on the roster, for managers and
   * registered participants until the mission is finished.
   */
  MISSION,
  /** Those of the reader's own ships, for everybody else. */
  OWN
}
