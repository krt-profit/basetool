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

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A loadout as a reader other than its owner sees it.
 *
 * @param dormant whether the ship type carries no loadouts at present, so no slot is read
 * @param paint the paint, or {@code null} for the factory one
 * @param slots the listed slots in game order, each before the ones below it
 * @param entriesWithoutSlot how many entries have no slot any more, 0 for a dormant loadout
 * @param qualities the qualities that count in the order of the slots, none for a dormant loadout
 * @param calculation the values, or {@code null} for a dormant loadout
 */
record ShownLoadout(
    boolean dormant,
    @Nullable LoadoutPaintDto paint,
    @NotNull @Unmodifiable List<ResolvedSlotDto> slots,
    int entriesWithoutSlot,
    @NotNull @Unmodifiable List<SlotQualityDto> qualities,
    @Nullable SharedCalculationDto calculation) {

  /**
   * Copies the lists.
   *
   * @param dormant whether the ship type carries no loadouts
   * @param paint the paint
   * @param slots the listed slots
   * @param entriesWithoutSlot how many entries have no slot
   * @param qualities the qualities that count
   * @param calculation the values
   */
  ShownLoadout {
    slots = List.copyOf(slots);
    qualities = List.copyOf(qualities);
  }
}
