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
 * What everyone with the code reads of a shared loadout (REQ-LOADOUT-038). The text of the record
 * masks the code.
 *
 * @param loadoutId the loadout
 * @param shareId the share's own id, which names its live-update room and ends with it
 * @param code the code, in the form its link carries
 * @param name the loadout's current name
 * @param shipTypeId the ship type
 * @param shipTypeName the ship type's name
 * @param buildVersion the Build the equipment was last saved with, or {@code null}
 * @param dormant whether the ship type carries no loadouts at present; then nothing else is shown
 * @param paint the paint, or {@code null} for the factory one
 * @param slots the listed slots in game order, each before the ones below it
 * @param entriesWithoutSlot how many entries have no slot any more
 * @param calculation the values, or {@code null} for a dormant loadout
 * @param basis the values of the reader's own loadout it is compared with, or {@code null} without
 *     one
 * @param owner the owner, {@code null} unless an administrator reads
 */
@DtoMirror
public record SharedLoadoutDto(
    @NotNull UUID loadoutId,
    @NotNull UUID shareId,
    @NotNull String code,
    @NotNull String name,
    @NotNull UUID shipTypeId,
    @NotNull String shipTypeName,
    @Nullable String buildVersion,
    boolean dormant,
    @Nullable LoadoutPaintDto paint,
    @NotNull @Unmodifiable List<SharedSlotDto> slots,
    int entriesWithoutSlot,
    @Nullable SharedCalculationDto calculation,
    @Nullable LoadoutValuesDto basis,
    @Nullable SharedLoadoutOwnerDto owner)
    implements ReadableLoadout {

  /**
   * Copies the slots.
   *
   * @param loadoutId the loadout
   * @param shareId the share's own id
   * @param code the code
   * @param name the loadout's name
   * @param shipTypeId the ship type
   * @param shipTypeName the ship type's name
   * @param buildVersion the Build of the last save
   * @param dormant whether the ship type carries no loadouts
   * @param paint the paint
   * @param slots the listed slots
   * @param entriesWithoutSlot how many entries have no slot
   * @param calculation the values
   * @param basis the values it is compared with
   * @param owner the owner, for an administrator
   */
  public SharedLoadoutDto {
    slots = List.copyOf(slots);
  }

  @Override
  public @NotNull @Unmodifiable List<ResolvedSlotDto> resolvedSlots() {
    return slots.stream().map(SharedSlotDto::resolved).toList();
  }

  /**
   * Tells whether something the owner set no longer holds, which keeps the loadout from being taken
   * over (REQ-LOADOUT-039).
   *
   * @return {@code true} for a stale entry or paint, or an entry without a slot
   */
  public boolean stale() {
    return entriesWithoutSlot > 0
        || (paint != null && paint.stale())
        || slots.stream().map(SharedSlotDto::entry).anyMatch(set -> set != null && set.stale());
  }

  /**
   * Names the loadout and not the code.
   *
   * @return the masked text
   */
  @Override
  public @NotNull String toString() {
    return "SharedLoadoutDto[loadoutId=" + loadoutId + "]";
  }
}
