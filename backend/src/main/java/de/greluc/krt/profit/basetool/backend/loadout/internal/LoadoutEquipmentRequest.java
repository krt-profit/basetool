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

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Write DTO that replaces everything a loadout sets (REQ-LOADOUT-003, REQ-LOADOUT-005): a slot that
 * is not named follows the default loadout.
 *
 * @param equipmentVersion the counter of slots and paint the caller last saw; a stale one is a 409
 * @param entries the slots the member sets, each at most once
 * @param paintItemId the paint, or {@code null} for the factory one
 * @param assignments who fires the top mounts the member assigns, each at most once; the preset
 *     decides a mount that is not named
 */
public record LoadoutEquipmentRequest(
    @NotNull @Min(0) Long equipmentVersion,
    @NotNull @Size(max = LoadoutEquipmentRequest.MAX_ENTRIES)
        List<@NotNull @Valid SlotEntryRequest> entries,
    @Nullable UUID paintItemId,
    @NotNull @Size(max = LoadoutEquipmentRequest.MAX_ENTRIES)
        List<@NotNull @Valid SlotAssignmentDto> assignments) {

  /** The most slots a save may set; no ship has as many. */
  static final int MAX_ENTRIES = 500;

  /**
   * Returns the equipment asked for.
   *
   * @return the equipment
   */
  @org.jetbrains.annotations.NotNull
  LoadoutEquipment equipment() {
    return LoadoutEquipment.of(
        entries.stream().map(SlotEntryRequest::entry).toList(),
        assignments.stream().map(SlotAssignmentDto::toAssignment).toList(),
        paintItemId);
  }
}
