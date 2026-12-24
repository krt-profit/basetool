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

import de.greluc.krt.profit.basetool.backend.loadout.api.SlotPartDto;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A loadout resolved against the current Build, as its owner reads it (REQ-LOADOUT-024).
 *
 * @param loadoutId the loadout
 * @param shipId the hangar ship
 * @param shipTypeId the ship's type
 * @param equipmentVersion the counter of the slots and the paint read here
 * @param buildVersion the Build the equipment was last saved with, or {@code null}
 * @param dormant whether the ship type carries no loadouts at present, so no slot is read
 * @param paint the paint the loadout names, or {@code null} for the factory one or a dormant
 *     loadout
 * @param slots the listed slots in game order, each before the ones below it
 * @param withoutSlot the entries whose slot is gone, every entry of a dormant loadout included
 */
public record LoadoutViewDto(
    @NotNull UUID loadoutId,
    @NotNull UUID shipId,
    @NotNull UUID shipTypeId,
    long equipmentVersion,
    @Nullable String buildVersion,
    boolean dormant,
    @Nullable LoadoutPaintDto paint,
    @NotNull @Unmodifiable List<ResolvedSlotDto> slots,
    @NotNull @Unmodifiable List<SlotPartDto> withoutSlot) {

  /**
   * Copies the lists.
   *
   * @param loadoutId the loadout
   * @param shipId the hangar ship
   * @param shipTypeId the ship's type
   * @param equipmentVersion the counter of the slots and the paint
   * @param buildVersion the Build of the last save
   * @param dormant whether the ship type carries no loadouts
   * @param paint the paint
   * @param slots the listed slots
   * @param withoutSlot the entries whose slot is gone
   */
  public LoadoutViewDto {
    slots = List.copyOf(slots);
    withoutSlot = List.copyOf(withoutSlot);
  }
}
