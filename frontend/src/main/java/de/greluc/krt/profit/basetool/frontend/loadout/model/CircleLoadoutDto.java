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
 * The loadout of a ship as officers of its unit and the circle of a mission read it
 * (REQ-LOADOUT-034).
 *
 * @param shipId the ship
 * @param shipTypeName the ship type's name
 * @param standard whether no loadout of the ship counts, so the default one is shown
 * @param buildVersion the Build the equipment was last saved with, or {@code null}
 * @param paint the paint, or {@code null} for the factory one
 * @param slots the listed slots in game order, each before the ones below it
 * @param entriesWithoutSlot how many entries have no slot any more
 * @param qualities the qualities that count, in the order of the slots
 * @param calculation the values
 */
@DtoMirror
public record CircleLoadoutDto(
    @NotNull UUID shipId,
    @NotNull String shipTypeName,
    boolean standard,
    @Nullable String buildVersion,
    @Nullable LoadoutPaintDto paint,
    @NotNull @Unmodifiable List<SharedSlotDto> slots,
    int entriesWithoutSlot,
    @NotNull @Unmodifiable List<SlotQualityDto> qualities,
    @NotNull SharedCalculationDto calculation)
    implements ReadableLoadout {

  /**
   * Copies the lists.
   *
   * @param shipId the ship
   * @param shipTypeName the ship type's name
   * @param standard whether the default loadout is shown
   * @param buildVersion the Build of the last save
   * @param paint the paint
   * @param slots the listed slots
   * @param entriesWithoutSlot how many entries have no slot
   * @param qualities the qualities that count
   * @param calculation the values
   */
  public CircleLoadoutDto {
    slots = List.copyOf(slots);
    qualities = List.copyOf(qualities);
  }

  @Override
  public @NotNull @Unmodifiable List<ResolvedSlotDto> resolvedSlots() {
    return slots.stream().map(SharedSlotDto::resolved).toList();
  }
}
