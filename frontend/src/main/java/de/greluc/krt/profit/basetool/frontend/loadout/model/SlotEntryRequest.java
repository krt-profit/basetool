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

/**
 * One slot a save sets (REQ-LOADOUT-003).
 *
 * @param slot the slot's path, the port names from the ship down joined with {@code /}, compared
 *     ignoring case
 * @param itemId the part, or {@code null} to leave the slot explicitly empty
 * @param acquisition how the member got the part, or {@code null} when not stated; an empty slot
 *     takes none
 * @param blueprintGuid the P4K GUID of the blueprint a crafted part was made from; {@code null}
 *     lets the server name it when the part has only one
 * @param qualities the qualities of a crafted part per recipe position, or {@code null} for none; a
 *     500 is not stored
 */
@DtoMirror
public record SlotEntryRequest(
    @NotNull String slot,
    @Nullable UUID itemId,
    @Nullable Acquisition acquisition,
    @Nullable UUID blueprintGuid,
    @Nullable List<PartQualityDto> qualities) {

  /**
   * Copies the lists.
   *
   * @param slot the slot's path
   * @param itemId the part
   * @param acquisition how the member got the part
   * @param blueprintGuid the P4K GUID of the blueprint a crafted part was made from
   * @param qualities the qualities of a crafted part per recipe position
   */
  public SlotEntryRequest {
    qualities = qualities == null ? null : List.copyOf(qualities);
  }
}
