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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutChoice;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Reads the loadout of a ship for the officers of its unit and the circle of a mission
 * (REQ-LOADOUT-034). It checks no access; the caller decides who reads. Callers hold a transaction.
 */
@Component
@RequiredArgsConstructor
class CircleLoadoutReader {

  private final OutfitResolver outfits;
  private final LoadoutRepository loadouts;
  private final LoadoutEquipmentStore store;
  private final ShownLoadoutReader reader;

  /**
   * Reads the loadout that counts, the default one when none does.
   *
   * @param ship the ship
   * @param choice which loadout the ship is shown with
   * @return the loadout without what is private
   * @throws NotFoundException when the ship's type carries no loadouts at present
   */
  @NotNull
  CircleLoadoutDto read(@NotNull Ship ship, @NotNull LoadoutChoice choice) {
    ShipType type = ship.getShipType();
    UUID loadoutId = outfits.loadoutOf(ship.getId(), choice);
    Loadout loadout =
        loadoutId == null
            ? null
            : Entities.require(loadouts.findById(loadoutId), LoadoutService.LOADOUT_NOT_FOUND);
    ShownLoadout shown =
        reader.read(type, loadout == null ? LoadoutEquipment.NONE : store.of(loadout));
    SharedCalculationDto calculation = shown.calculation();
    if (calculation == null) {
      throw new NotFoundException(LoadoutShips.SHIP_NOT_FOUND);
    }
    return new CircleLoadoutDto(
        ship.getId(),
        type.getName(),
        loadout == null,
        loadout == null ? null : loadout.getBuildVersion(),
        shown.paint(),
        shown.slots().stream().map(SharedSlotDto::of).toList(),
        shown.entriesWithoutSlot(),
        shown.qualities(),
        calculation);
  }
}
