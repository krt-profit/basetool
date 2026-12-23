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

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Which ports are slots of a ship loadout (REQ-LOADOUT-029): one with an equipment type, or one
 * without a type that holds equipment; every other type is known to be left out or unknown.
 */
class LoadoutSlotKindTest {

  @Test
  void theEquipmentTypesAreThoseOfTheRequirement_byGroup() {
    assertThat(types(LoadoutSlotGroup.WEAPONS))
        .containsExactlyInAnyOrder(
            "WeaponGun",
            "Turret",
            "TurretBase",
            "UtilityTurret",
            "TractorBeam",
            "WeaponMining",
            "MiningModifier",
            "SalvageHead",
            "SalvageModifier",
            "EMP",
            "QuantumInterdictionGenerator");
    assertThat(types(LoadoutSlotGroup.MISSILES))
        .containsExactlyInAnyOrder(
            "MissileLauncher", "GroundVehicleMissileLauncher", "BombLauncher", "Missile", "Bomb");
    assertThat(types(LoadoutSlotGroup.DEFENCE)).containsExactly("Shield");
    assertThat(types(LoadoutSlotGroup.POWER_AND_COOLING))
        .containsExactlyInAnyOrder("PowerPlant", "Cooler");
    assertThat(types(LoadoutSlotGroup.DRIVE))
        .containsExactlyInAnyOrder("QuantumDrive", "JumpDrive", "FlightController");
    assertThat(types(LoadoutSlotGroup.SYSTEMS))
        .containsExactlyInAnyOrder("Radar", "LifeSupportGenerator", "Module");
  }

  @ParameterizedTest
  @EnumSource(LoadoutSlotKind.class)
  void everyEquipmentTypeIsASlotAndKnown(LoadoutSlotKind kind) {
    assertThat(LoadoutSlotKind.ofPort(List.of(kind.getPortType()), null)).isEqualTo(kind);
    assertThat(LoadoutPortTypes.isKnown(kind.getPortType())).isTrue();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "Display",
        "Battery",
        "Seat",
        "Decal",
        "Relay",
        "WeaponPersonal",
        "Avionics",
        "GravityGenerator",
        "Container",
        "ExternalFuelTank"
      })
  void aLeftOutTypeIsNoSlotButKnown(String type) {
    assertThat(LoadoutSlotKind.ofPort(List.of(type), "WeaponGun")).isNull();
    assertThat(LoadoutPortTypes.isKnown(type)).isTrue();
  }

  @Test
  void aTypeOnNeitherListIsNoSlotAndUnknown() {
    assertThat(LoadoutSlotKind.ofPort(List.of("HoloEmitter"), null)).isNull();
    assertThat(LoadoutPortTypes.isKnown("HoloEmitter")).isFalse();
  }

  @Test
  void oneEquipmentTypeAmongOthersMakesTheSlot_andTheFirstOneNamesIt() {
    assertThat(LoadoutSlotKind.ofPort(List.of("Misc", "Turret.GunTurret", "WeaponGun.Gun"), null))
        .isEqualTo(LoadoutSlotKind.TURRET);
  }

  @Test
  void aPortWithoutATypeCountsByItsFactoryPart() {
    assertThat(LoadoutSlotKind.ofPort(List.of(), "Shield")).isEqualTo(LoadoutSlotKind.SHIELD);
    assertThat(LoadoutSlotKind.ofPort(List.of(), "Display")).isNull();
    assertThat(LoadoutSlotKind.ofPort(List.of(), null)).isNull();
  }

  private static List<String> types(LoadoutSlotGroup group) {
    return Arrays.stream(LoadoutSlotKind.values())
        .filter(kind -> kind.getGroup() == group)
        .map(LoadoutSlotKind::getPortType)
        .toList();
  }
}
