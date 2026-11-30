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

package de.greluc.krt.profit.basetool.backend.hangar.api;

/**
 * Why a ship leaves the mission units that carry it (REQ-HANGAR-006). The gap notice carries the
 * constant's name as its {@code causeCode}, which picks the notice's text.
 */
public enum ShipLeaveCause {

  /** The ship is deleted from its owner's hangar. */
  DELETED,

  /** The ship's type became a concept ship, which missions do not fly; the ship stays held. */
  NOT_FLIGHT_READY,

  /**
   * The member no longer holds the loaner: its last granting ship went, or the catalogue stopped
   * granting it (REQ-HANGAR-036); its row is deleted.
   */
  LOANER_ENDED,

  /**
   * The member or an administrator hid the loaner (REQ-HANGAR-044), which counts as the loaner
   * leaving; its row stays.
   */
  LOANER_HIDDEN;

  /**
   * Whether the units of a {@code COMPLETED} or {@code CANCELLED} mission let go of the ship too. A
   * deleted ship, an ended loaner and a hidden one leave every unit; a ship that stays held and
   * shown stays in the finished missions, which are history.
   *
   * @return {@code true} when every unit lets go of the ship
   */
  public boolean leavesFinishedMissions() {
    return switch (this) {
      case DELETED, LOANER_ENDED, LOANER_HIDDEN -> true;
      case NOT_FLIGHT_READY -> false;
    };
  }
}
