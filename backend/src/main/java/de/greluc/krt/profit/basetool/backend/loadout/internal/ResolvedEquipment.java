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

import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutPaintView;
import de.greluc.krt.profit.basetool.backend.loadout.api.ResolvedSlotView;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Some equipment resolved for other modules.
 *
 * @param dormant whether the ship type carries no loadouts at present; then it has no slots
 * @param paint the paint, or {@code null} for the factory one
 * @param slots every listed slot in game order, each before the ones below it
 * @param entriesWithoutSlot how many entries have no slot any more, 0 while dormant
 */
record ResolvedEquipment(
    boolean dormant,
    @Nullable LoadoutPaintView paint,
    @NotNull @Unmodifiable List<ResolvedSlotView> slots,
    int entriesWithoutSlot) {

  /**
   * Copies the slots.
   *
   * @param dormant whether it is dormant
   * @param paint the paint
   * @param slots the slots
   * @param entriesWithoutSlot how many entries have no slot
   */
  ResolvedEquipment {
    slots = List.copyOf(slots);
  }
}
