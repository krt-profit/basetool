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

import java.util.Arrays;
import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The equipment a slot of a ship loadout takes, one constant per port type (REQ-LOADOUT-029). A
 * port whose types name none of these is no slot; {@link LoadoutPortTypes} tells a type left out
 * from one nobody has placed yet.
 */
@Getter
@RequiredArgsConstructor
public enum LoadoutSlotKind {

  /** A gun. */
  WEAPON_GUN("WeaponGun", LoadoutSlotGroup.WEAPONS),

  /** A turret or gimbal mount. */
  TURRET("Turret", LoadoutSlotGroup.WEAPONS),

  /** A manned or remote turret on its base. */
  TURRET_BASE("TurretBase", LoadoutSlotGroup.WEAPONS),

  /** A turret for tools. */
  UTILITY_TURRET("UtilityTurret", LoadoutSlotGroup.WEAPONS),

  /** A tractor beam. */
  TRACTOR_BEAM("TractorBeam", LoadoutSlotGroup.WEAPONS),

  /** A mining laser. */
  WEAPON_MINING("WeaponMining", LoadoutSlotGroup.WEAPONS),

  /** A mining module. */
  MINING_MODIFIER("MiningModifier", LoadoutSlotGroup.WEAPONS),

  /** A salvage head. */
  SALVAGE_HEAD("SalvageHead", LoadoutSlotGroup.WEAPONS),

  /** A salvage module. */
  SALVAGE_MODIFIER("SalvageModifier", LoadoutSlotGroup.WEAPONS),

  /** An EMP generator. */
  EMP("EMP", LoadoutSlotGroup.WEAPONS),

  /** A quantum interdiction generator. */
  QUANTUM_INTERDICTION_GENERATOR("QuantumInterdictionGenerator", LoadoutSlotGroup.WEAPONS),

  /** A missile rack. */
  MISSILE_LAUNCHER("MissileLauncher", LoadoutSlotGroup.MISSILES),

  /** A missile rack of a ground vehicle. */
  GROUND_VEHICLE_MISSILE_LAUNCHER("GroundVehicleMissileLauncher", LoadoutSlotGroup.MISSILES),

  /** A bomb rack. */
  BOMB_LAUNCHER("BombLauncher", LoadoutSlotGroup.MISSILES),

  /** A missile or torpedo. */
  MISSILE("Missile", LoadoutSlotGroup.MISSILES),

  /** A bomb. */
  BOMB("Bomb", LoadoutSlotGroup.MISSILES),

  /** A shield generator. */
  SHIELD("Shield", LoadoutSlotGroup.DEFENCE),

  /** A power plant. */
  POWER_PLANT("PowerPlant", LoadoutSlotGroup.POWER_AND_COOLING),

  /** A cooler. */
  COOLER("Cooler", LoadoutSlotGroup.POWER_AND_COOLING),

  /** A quantum drive. */
  QUANTUM_DRIVE("QuantumDrive", LoadoutSlotGroup.DRIVE),

  /** A jump drive. */
  JUMP_DRIVE("JumpDrive", LoadoutSlotGroup.DRIVE),

  /** A flight controller. */
  FLIGHT_CONTROLLER("FlightController", LoadoutSlotGroup.DRIVE),

  /** A radar. */
  RADAR("Radar", LoadoutSlotGroup.SYSTEMS),

  /** A life support generator. */
  LIFE_SUPPORT_GENERATOR("LifeSupportGenerator", LoadoutSlotGroup.SYSTEMS),

  /** A ship module. */
  MODULE("Module", LoadoutSlotGroup.SYSTEMS);

  private static final Map<String, LoadoutSlotKind> BY_PORT_TYPE =
      Arrays.stream(values())
          .collect(Collectors.toUnmodifiableMap(LoadoutSlotKind::getPortType, Function.identity()));

  /** The separator between a port type and its subtype. */
  private static final char SUB_TYPE_SEPARATOR = '.';

  /** The port type as the game files spell it, without a subtype. */
  @NotNull private final String portType;

  /** The group the slot is listed under. */
  @NotNull private final LoadoutSlotGroup group;

  /**
   * Returns the kind of one port type.
   *
   * @param type the port type, with or without a {@code .SubType}
   * @return the kind, or {@code null} when the type is no equipment
   */
  @Nullable
  public static LoadoutSlotKind ofType(@NotNull String type) {
    return BY_PORT_TYPE.get(withoutSubType(type));
  }

  /**
   * Returns the kind of slot a port is.
   *
   * @param types the port's types, each with or without a {@code .SubType}
   * @param factoryPartType the item type of the port's factory part, which decides for a port that
   *     states no type, or {@code null}
   * @return the kind of the first type that is equipment, or {@code null} when the port is no slot
   */
  @Nullable
  public static LoadoutSlotKind ofPort(
      @NotNull Collection<String> types, @Nullable String factoryPartType) {
    if (types.isEmpty()) {
      return factoryPartType == null ? null : ofType(factoryPartType);
    }
    return types.stream()
        .map(LoadoutSlotKind::ofType)
        .filter(Objects::nonNull)
        .findFirst()
        .orElse(null);
  }

  /**
   * Returns a port type without its subtype.
   *
   * @param type the port type, with or without a {@code .SubType}
   * @return the type alone
   */
  @NotNull
  private static String withoutSubType(@NotNull String type) {
    int separator = type.indexOf(SUB_TYPE_SEPARATOR);
    return separator < 0 ? type : type.substring(0, separator);
  }
}
