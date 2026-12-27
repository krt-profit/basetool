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
import org.jetbrains.annotations.NotNull;

/**
 * Who fires the top mount on a slot, as the member set it (REQ-LOADOUT-010).
 *
 * @param slot the slot's path
 * @param assignment who fires it
 */
record SlotAssignment(@NotNull String slot, @NotNull WeaponAssignment assignment)
    implements SlotSetting<SlotAssignment> {

  @Override
  public @NotNull SlotAssignment spelled(@NotNull String spelling) {
    return new SlotAssignment(spelling, assignment);
  }
}
