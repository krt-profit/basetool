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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.loadout.api.WeaponAssignment;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * A row of {@code ship_loadout_weapon_assignment}, read without managing it.
 *
 * @param loadoutId the loadout
 * @param slotPath the slot's path as the catalogue spelled it
 * @param assignment who fires it
 */
record StoredAssignment(
    @NotNull UUID loadoutId, @NotNull String slotPath, @NotNull WeaponAssignment assignment) {

  /**
   * Reads the row.
   *
   * @return what the member set
   */
  @NotNull
  SlotAssignment setting() {
    return new SlotAssignment(slotPath, assignment);
  }
}
