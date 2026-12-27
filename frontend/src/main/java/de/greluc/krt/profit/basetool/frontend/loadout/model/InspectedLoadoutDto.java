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
 * A member's loadout as an administrator reads it (REQ-LOADOUT-036).
 *
 * @param loadoutId the loadout
 * @param name its name
 * @param erkulUrl its link to erkul.games, or {@code null}
 * @param shipTypeId the ship type
 * @param shipTypeName the ship type's name
 * @param buildVersion the Build the equipment was last saved with, or {@code null}
 * @param dormant whether the ship type carries no loadouts at present; then no slot is shown
 * @param shared whether the member shares it by a code
 * @param paint the paint, or {@code null} for the factory one
 * @param slots the listed slots in game order, each before the ones below it
 * @param entriesWithoutSlot how many entries have no slot any more
 * @param qualities the qualities that count, by the names of their positions
 * @param calculation the values, or {@code null} for a dormant loadout
 */
@DtoMirror
public record InspectedLoadoutDto(
    @NotNull UUID loadoutId,
    @NotNull String name,
    @Nullable String erkulUrl,
    @NotNull UUID shipTypeId,
    @NotNull String shipTypeName,
    @Nullable String buildVersion,
    boolean dormant,
    boolean shared,
    @Nullable LoadoutPaintDto paint,
    @NotNull @Unmodifiable List<ResolvedSlotDto> slots,
    int entriesWithoutSlot,
    @NotNull @Unmodifiable List<SlotQualityDto> qualities,
    @Nullable SharedCalculationDto calculation)
    implements ReadableLoadout {

  /**
   * Copies the lists.
   *
   * @param loadoutId the loadout
   * @param name its name
   * @param erkulUrl its link
   * @param shipTypeId the ship type
   * @param shipTypeName the ship type's name
   * @param buildVersion the Build of the last save
   * @param dormant whether the ship type carries no loadouts
   * @param shared whether it is shared
   * @param paint the paint
   * @param slots the listed slots
   * @param entriesWithoutSlot how many entries have no slot
   * @param qualities the qualities that count
   * @param calculation the values
   */
  public InspectedLoadoutDto {
    slots = List.copyOf(slots);
    qualities = List.copyOf(qualities);
  }

  @Override
  public @NotNull @Unmodifiable List<ResolvedSlotDto> resolvedSlots() {
    return slots;
  }

  /**
   * Names the loadout by its id only.
   *
   * @return the masked text
   */
  @Override
  public @NotNull String toString() {
    return "InspectedLoadoutDto[loadoutId=" + loadoutId + "]";
  }
}
