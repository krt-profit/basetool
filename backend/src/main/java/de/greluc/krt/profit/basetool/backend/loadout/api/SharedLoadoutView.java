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

package de.greluc.krt.profit.basetool.backend.loadout.api;

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A shared loadout as other modules read it: the build, without the owner, how they got a part and
 * any computed value (REQ-LOADOUT-038, REQ-LXCH-009).
 *
 * @param name the loadout's current name
 * @param shipTypeId the ship type
 * @param buildVersion the Build the equipment was last saved with, or {@code null}
 * @param dormant whether the ship type carries no loadouts at present; then it has no slots
 * @param paint the paint, or {@code null} for the factory one
 * @param slots every listed slot in game order, each before the ones below it
 * @param entriesWithoutSlot how many entries have no slot any more, 0 for a dormant loadout
 */
public record SharedLoadoutView(
    @NotNull String name,
    @NotNull UUID shipTypeId,
    @Nullable String buildVersion,
    boolean dormant,
    @Nullable LoadoutPaintView paint,
    @NotNull @Unmodifiable List<ResolvedSlotView> slots,
    int entriesWithoutSlot) {

  /**
   * Copies the slots.
   *
   * @param name the name
   * @param shipTypeId the ship type
   * @param buildVersion the Build of the last save
   * @param dormant whether it is dormant
   * @param paint the paint
   * @param slots the slots
   * @param entriesWithoutSlot how many entries have no slot
   */
  public SharedLoadoutView {
    slots = List.copyOf(slots);
  }
}
