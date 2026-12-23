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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.Set;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The port types a ship loadout leaves out, beside the equipment of {@link LoadoutSlotKind}
 * (REQ-LOADOUT-029). A type on neither list needs a decision, so the P4K import reports it.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class LoadoutPortTypes {

  /** The types known to be no equipment slot. */
  @NotNull @Unmodifiable
  private static final Set<String> LEFT_OUT =
      Set.of(
          "AIModule",
          "AirTrafficController",
          "AmmoBox",
          "AmmoCrate",
          "Armor",
          "AttachedPart",
          "Avionics",
          "Battery",
          "Button",
          "CapacitorAssignmentController",
          "Cargo",
          "CargoGrid",
          "Char_Accessory_Eyes",
          "Char_Accessory_Head",
          "Char_Armor_Arms",
          "Char_Armor_Backpack",
          "Char_Armor_Feet",
          "Char_Armor_Helmet",
          "Char_Armor_Legs",
          "Char_Armor_Torso",
          "Char_Armor_Undersuit",
          "Char_Body",
          "Char_Clothing_Backpack",
          "Char_Clothing_Feet",
          "Char_Clothing_Hands",
          "Char_Clothing_Hat",
          "Char_Clothing_Legs",
          "Char_Clothing_Liner",
          "Char_Clothing_Torso_0",
          "Char_Clothing_Torso_1",
          "Char_Clothing_Torso_2",
          "Char_Flair",
          "Char_Hair_Color",
          "Char_Hair_Prop",
          "Char_Head",
          "Char_Head_Beard",
          "Char_Head_Eyebrow",
          "Char_Head_Eyelash",
          "Char_Head_Eyes",
          "Char_Head_Hair",
          "Char_Head_Piercings",
          "Char_Head_Stubble",
          "Char_Lens",
          "Char_Skin_Color",
          "Cloth",
          "CommsController",
          "Computer",
          "Container",
          "ControlPanel",
          "CoolerController",
          "Crafter",
          "Currency",
          "Decal",
          "Display",
          "DockingAnimator",
          "DockingCollar",
          "Door",
          "DoorController",
          "Drink",
          "EnergyController",
          "ExternalFuelTank",
          "FPS_Consumable",
          "FPS_Deployable",
          "FPS_Radar",
          "Flair_Cockpit",
          "Flair_Floor",
          "Flair_Surface",
          "Food",
          "FuelController",
          "FuelIntake",
          "FuelTank",
          "Gadget",
          "GravityGenerator",
          "Interior",
          "LandingSystem",
          "LifeSupportSystem",
          "LifeSupportTank",
          "Light",
          "LightController",
          "Lightgroup",
          "MISC",
          "MainThruster",
          "ManneuverThruster",
          "MiningController",
          "Misc",
          "MissileController",
          "MobiGlas",
          "MultiLight",
          "NOITEM_Vehicle",
          "Paints",
          "PersonalInnerThought",
          "Ping",
          "Powerplant - Power",
          "QuantumFuelTank",
          "Relay",
          "RemovableBlade",
          "RemovableChip",
          "Room",
          "SalvageController",
          "SalvageFieldEmitter",
          "SalvageFieldSupporter",
          "SalvageFillerStation",
          "SalvageInternalStorage",
          "Scanner",
          "Seat",
          "SeatAccess",
          "SeatDashboard",
          "SelfDestruct",
          "Sensor",
          "ShieldController",
          "StatusScreen",
          "Suit",
          "TargetSelector",
          "ToolArm",
          "TowingBeam",
          "Transponder",
          "UNDEFINED",
          "Usable",
          "Useable",
          "Visor",
          "WeaponAttachment",
          "WeaponController",
          "WeaponDefensive",
          "WeaponMount",
          "WeaponPersonal",
          "WeaponRegenPool",
          "WheeledController");

  /**
   * Tells whether a port type is on one of the two lists.
   *
   * @param type the port type without a subtype
   * @return {@code true} for equipment and for a type known to be left out
   */
  public static boolean isKnown(@NotNull String type) {
    return LoadoutSlotKind.ofType(type) != null || LEFT_OUT.contains(type);
  }
}
