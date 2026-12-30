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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipComponentType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Projects the catalogue fields needed to classify an owned blueprint.
 *
 * @param productKey ownership key
 * @param productName display name used for variant grouping
 * @param type effective catalogue type
 * @param subType effective catalogue subtype
 * @param classification Wiki classification
 * @param kind merged catalogue kind
 */
public record BlueprintOutput(
    String productKey,
    String productName,
    @Nullable String type,
    @Nullable String subType,
    @Nullable String classification,
    @Nullable GameItemKind kind) {

  /**
   * Classifies the crafted item independently of its display name.
   *
   * @return the matching filter category, including unresolved products under other
   */
  public @NotNull BlueprintCategory category() {
    String path = classification == null ? "" : classification;
    if ("WeaponAttachment".equals(type)
        || path.startsWith("FPS.WeaponAttachment.")
        || kind == GameItemKind.WEAPON_ATTACHMENT) {
      return switch (subType) {
        case "IronSight", "Sight", "Scope", "Optic", "Optics" -> BlueprintCategory.SIGHTS;
        case "Magazine" -> BlueprintCategory.MAGAZINES;
        case null, default ->
            switch (path) {
              case "FPS.WeaponAttachment.Optics", "FPS.WeaponAttachment.IronSight" ->
                  BlueprintCategory.SIGHTS;
              case "FPS.WeaponAttachment.Magazine" -> BlueprintCategory.MAGAZINES;
              default -> BlueprintCategory.ATTACHMENTS;
            };
      };
    }
    if ("Gadget".equals(type)
        || "Gadget".equals(subType)
        || "Tool".equals(subType)
        || "Tool".equals(type)
        || path.startsWith("FPS.Tool")
        || path.startsWith("FPS.Gadget")) {
      return BlueprintCategory.TOOLS;
    }
    if ("WeaponPersonal".equals(type) || path.startsWith("FPS.Weapon.")) {
      return BlueprintCategory.WEAPONS;
    }
    if ((type != null && type.startsWith("Char_Armor_")) || path.startsWith("FPS.Armor")) {
      return BlueprintCategory.ARMOR;
    }
    if ((type != null && type.startsWith("Char_Clothing_")) || path.startsWith("FPS.Clothing")) {
      return BlueprintCategory.CLOTHING;
    }
    return switch (ShipComponentType.fromWikiType(type)) {
      case QUANTUM_DRIVE -> BlueprintCategory.QUANTUM_DRIVES;
      case WEAPON_GUN, MISSILE, MISSILE_LAUNCHER, BOMB, BOMB_LAUNCHER, TURRET, EMP ->
          BlueprintCategory.VEHICLE_WEAPONS;
      case null -> fallback(path);
      default -> BlueprintCategory.COMPONENTS;
    };
  }

  private boolean isConsumable() {
    return switch (type) {
      case "FPS_Consumable", "Food", "Drink", "Bottle" -> true;
      case "Misc" -> "Consumable".equals(subType);
      case null, default -> false;
    };
  }

  private @NotNull BlueprintCategory fallback(@NotNull String path) {
    if ("GroundVehicleMissileLauncher".equals(type)) {
      return BlueprintCategory.VEHICLE_WEAPONS;
    }
    if (isConsumable() || path.startsWith("FPS.Consumable")) {
      return BlueprintCategory.CONSUMABLES;
    }
    if (path.endsWith(".QuantumDrive")) {
      return BlueprintCategory.QUANTUM_DRIVES;
    }
    if (path.startsWith("Ship.Weapon.")) {
      return BlueprintCategory.VEHICLE_WEAPONS;
    }
    if (path.startsWith("Ship.")) {
      return BlueprintCategory.COMPONENTS;
    }
    return switch (kind) {
      case WEAPON -> BlueprintCategory.WEAPONS;
      case WEAPON_ATTACHMENT -> BlueprintCategory.ATTACHMENTS;
      case VEHICLE_WEAPON -> BlueprintCategory.VEHICLE_WEAPONS;
      case VEHICLE_ITEM -> BlueprintCategory.COMPONENTS;
      case ARMOR -> BlueprintCategory.ARMOR;
      case CLOTHING -> BlueprintCategory.CLOTHING;
      case FOOD -> BlueprintCategory.CONSUMABLES;
      case null -> BlueprintCategory.OTHER;
      case GENERIC -> BlueprintCategory.OTHER;
    };
  }
}
