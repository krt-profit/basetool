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
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What a loadout sets, as its owner reads it (REQ-LOADOUT-003).
 *
 * @param loadoutId the loadout
 * @param shipId the hangar ship
 * @param equipmentVersion the counter of slots and paint, echoed by {@link LoadoutEquipmentRequest}
 * @param buildVersion the Build the equipment was last saved with, or {@code null} before the first
 *     save
 * @param paintItemId the paint, or {@code null} for the factory one
 * @param entries the slots the member set, by path
 */
public record LoadoutEquipmentDto(
    @NotNull UUID loadoutId,
    @NotNull UUID shipId,
    long equipmentVersion,
    @Nullable String buildVersion,
    @Nullable UUID paintItemId,
    @NotNull @Unmodifiable List<SlotEntryDto> entries) {

  /**
   * Copies the entries.
   *
   * @param loadoutId the loadout
   * @param shipId the hangar ship
   * @param equipmentVersion the counter of slots and paint
   * @param buildVersion the Build of the last save
   * @param paintItemId the paint
   * @param entries the slots the member set
   */
  public LoadoutEquipmentDto {
    entries = List.copyOf(entries);
  }

  /**
   * Maps a loadout.
   *
   * @param loadout the stored loadout
   * @param equipment what it sets
   * @return the DTO
   */
  static @NotNull LoadoutEquipmentDto of(
      @NotNull Loadout loadout, @NotNull LoadoutEquipment equipment) {
    return new LoadoutEquipmentDto(
        loadout.getId(),
        loadout.getShipId(),
        loadout.getEquipmentVersion(),
        loadout.getBuildVersion(),
        equipment.paintItemId(),
        equipment.entries().values().stream().map(SlotEntryDto::of).toList());
  }
}
