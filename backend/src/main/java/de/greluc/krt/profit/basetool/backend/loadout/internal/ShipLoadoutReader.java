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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutShipTypes;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Resolves equipment on a ship type, dormant ones included. Callers hold a transaction. */
@Component
@RequiredArgsConstructor
class ShipLoadoutReader {

  private final LoadoutShipTypes shipTypes;
  private final LoadoutEquipmentRules rules;
  private final LoadoutCatalogueReader catalogueReader;

  /**
   * Resolves some equipment.
   *
   * @param type the ship type
   * @param equipment what is set on it
   * @return the resolved slots with the snapshot they were read from
   * @throws LoadoutRefusedException when the catalogue lacks a named item
   */
  @NotNull
  ShipLoadout read(@NotNull ShipType type, @NotNull LoadoutEquipment equipment) {
    if (!shipTypes.carriesLoadouts(type)) {
      return new ShipLoadout(
          true,
          catalogueReader.read(Set.of(), equipment.itemIds()),
          new ResolvedLoadout(List.of(), List.copyOf(equipment.entries().values()), null));
    }
    return readCarrying(type, equipment);
  }

  /**
   * Resolves equipment on a type already checked to carry loadouts in this transaction.
   *
   * @param type the ship type
   * @param equipment the selected parts
   * @return the resolved slots and catalogue snapshot
   */
  @NotNull
  ShipLoadout readCarrying(@NotNull ShipType type, @NotNull LoadoutEquipment equipment) {
    UUID typeId = type.getId();
    LoadoutCatalogue catalogue = rules.catalogueOf(typeId, equipment);
    return new ShipLoadout(false, catalogue, LoadoutResolver.resolve(typeId, equipment, catalogue));
  }
}
