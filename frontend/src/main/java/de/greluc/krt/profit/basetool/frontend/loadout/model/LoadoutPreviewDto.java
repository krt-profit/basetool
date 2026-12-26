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

package de.greluc.krt.profit.basetool.frontend.loadout.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Some slots of a ship resolved against the current Build (REQ-LOADOUT-024).
 *
 * @param shipId the hangar ship
 * @param shipTypeId the ship's type
 * @param dormant whether the ship type carries no loadouts; then no slot is listed and every entry
 *     is one without a slot
 * @param paint the paint, or {@code null} for the factory paint
 * @param slots the listed slots in game order, each before the ones below it
 * @param withoutSlot the entries whose slot is gone
 * @param recipes the blueprints that craft the parts the member marked as crafted
 */
@DtoMirror
public record LoadoutPreviewDto(
    @NotNull UUID shipId,
    @NotNull UUID shipTypeId,
    boolean dormant,
    @Nullable LoadoutPaintDto paint,
    @NotNull @Unmodifiable List<ResolvedSlotDto> slots,
    @NotNull @Unmodifiable List<SlotPartDto> withoutSlot,
    @NotNull @Unmodifiable List<PartRecipeDto> recipes) {

  /**
   * Copies the lists.
   *
   * @param shipId the hangar ship
   * @param shipTypeId the ship's type
   * @param dormant whether the ship type carries no loadouts
   * @param paint the paint
   * @param slots the listed slots in game order
   * @param withoutSlot the entries whose slot is gone
   * @param recipes the blueprints of the crafted parts
   */
  public LoadoutPreviewDto {
    slots = List.copyOf(slots);
    withoutSlot = List.copyOf(withoutSlot);
    recipes = List.copyOf(recipes);
  }
}
