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

package de.greluc.krt.profit.basetool.backend.travel.api;

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/** Answers which quantum drive ships fly with (REQ-TRADE-019). */
public interface ShipDrives {

  /**
   * Finds the effective drive of some ships: the one chosen for the journey, else the one of the
   * stored ship's loadout, else the type's factory drive. The caller checks who may ask about a
   * stored ship.
   *
   * @param ships the ships
   * @return one answer per ship, in their order
   */
  @NotNull
  @Unmodifiable
  List<ShipDrive> effectiveOf(@NotNull List<ShipDriveQuery> ships);

  /**
   * Finds the drive some ships fly with when each has the loadout the caller read.
   *
   * @param ships the ships
   * @return one answer per ship, in their order, the one {@link #effectiveOf} gives for a stored
   *     ship whose active loadout says the same
   */
  @NotNull
  @Unmodifiable
  List<ShipDrive> flownWith(@NotNull List<EquippedShip> ships);

  /**
   * Lists the drives a member can choose for a ship type.
   *
   * @param shipTypeId the ship type
   * @return the drives a choice of is not refused
   */
  @NotNull
  DriveChoices choicesFor(@NotNull UUID shipTypeId);
}
