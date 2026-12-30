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

package de.greluc.krt.profit.basetool.backend.blueprint.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemKind;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Checks output classification independently of localized product names. */
class BlueprintOutputTest {
  @ParameterizedTest
  @CsvSource({
    "WeaponAttachment,IronSight,,WEAPON_ATTACHMENT,SIGHTS",
    "WeaponAttachment,Magazine,,WEAPON_ATTACHMENT,MAGAZINES",
    "WeaponAttachment,Barrel,,WEAPON_ATTACHMENT,ATTACHMENTS",
    ",,FPS.WeaponAttachment.Optics,GENERIC,SIGHTS",
    "WeaponPersonal,Gadget,,WEAPON,TOOLS",
    "Gadget,,,GENERIC,TOOLS",
    "WeaponPersonal,Rifle,,GENERIC,WEAPONS",
    "QuantumDrive,,,VEHICLE_ITEM,QUANTUM_DRIVES",
    "WeaponGun,,,VEHICLE_ITEM,VEHICLE_WEAPONS",
    "GroundVehicleMissileLauncher,,,GENERIC,VEHICLE_WEAPONS",
    "Cooler,,,GENERIC,COMPONENTS",
    "Char_Armor_Helmet,,,GENERIC,ARMOR",
    ",,FPS.Clothing.Hat,,CLOTHING",
    ",,,FOOD,CONSUMABLES",
    "FPS_Consumable,,,GENERIC,CONSUMABLES",
    "Food,,,GENERIC,CONSUMABLES",
    "Drink,,,GENERIC,CONSUMABLES",
    "Bottle,,,GENERIC,CONSUMABLES",
    "Misc,Consumable,,GENERIC,CONSUMABLES",
    ",,FPS.Consumable.Food,GENERIC,CONSUMABLES",
    ",,,,OTHER"
  })
  void classifiesOutput(
      String type,
      String subtype,
      String path,
      GameItemKind kind,
      BlueprintOutputCategory expected) {
    assertEquals(
        expected, new BlueprintOutput("id", "Product", type, subtype, path, kind).category());
  }
}
