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
 * A loadout resolved against the current Build (REQ-LXCH-004, REQ-LOADOUT-024).
 *
 * @param id the loadout
 * @param shipId its ship, a {@code ship.id}
 * @param counters its counters
 * @param dormant whether the ship's type carries no loadouts at present; then it has no slots
 * @param paint its paint, or {@code null} for the factory one
 * @param slots every listed slot in game order, each before the ones below it
 */
public record ResolvedLoadoutView(
    @NotNull UUID id,
    @NotNull UUID shipId,
    @NotNull LoadoutCounters counters,
    boolean dormant,
    @Nullable LoadoutPaintView paint,
    @NotNull @Unmodifiable List<ResolvedSlotView> slots) {

  /**
   * Copies the slots.
   *
   * @param id the loadout
   * @param shipId its ship
   * @param counters its counters
   * @param dormant whether it is dormant
   * @param paint its paint
   * @param slots the slots
   */
  public ResolvedLoadoutView {
    slots = List.copyOf(slots);
  }
}
