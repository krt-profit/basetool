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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** Which ports of a default loadout a member's loadout offers as slots (REQ-LXCH-005). */
class OfferedSlotsTest {

  private static final UUID SHIP = UUID.randomUUID();

  private final List<ShipTypeLoadoutPort> ports = new ArrayList<>();

  @Test
  void anEquipmentPortIsOfferedAsTheKindOfItsFirstEquipmentType() {
    port(null, "hardpoint_weapon", List.of("Display", "Turret.GunTurret", "WeaponGun"));

    assertThat(offered(Map.of()))
        .containsOnly(Map.entry("hardpoint_weapon", LoadoutSlotKind.TURRET));
  }

  @Test
  void aPortOfATypeThatIsLeftOutIsNotOffered() {
    port(null, "seat", List.of("Seat"));
    port(null, "battery", List.of("Battery"));

    assertThat(offered(Map.of())).isEmpty();
  }

  @Test
  void aPortWithoutATypeFollowsItsFactoryPart() {
    UUID part = UUID.randomUUID();
    port(null, "known", List.of()).setGameItemId(part);
    port(null, "unknown", List.of()).setGameItemId(UUID.randomUUID());
    port(null, "empty", List.of());

    assertThat(offered(Map.of(part, "Cooler")))
        .containsOnly(Map.entry("known", LoadoutSlotKind.COOLER));
  }

  @Test
  void aHiddenPortHidesThePortsBelowIt() {
    ShipTypeLoadoutPort hidden = port(null, "hidden", List.of("Turret"));
    hidden.setFlags(List.of("invisible"));
    port(hidden, "gun", List.of("WeaponGun"));

    assertThat(offered(Map.of())).isEmpty();
  }

  @Test
  void aHiddenShieldPortIsOfferedUnlessItIsFixed() {
    port(null, "shield", List.of("Shield")).setFlags(List.of("invisible"));
    port(null, "fixed", List.of("Shield")).setFlags(List.of("invisible", "uneditable"));

    assertThat(offered(Map.of())).containsOnly(Map.entry("shield", LoadoutSlotKind.SHIELD));
  }

  @Test
  void aPathThatTwoPortsShareIsNotOfferedAndAnotherSpellingFindsASlot() {
    port(null, "Rack", List.of("MissileLauncher"));
    port(null, "rack", List.of("MissileLauncher"));
    ShipTypeLoadoutPort turret = port(null, "Turret", List.of("Turret"));
    port(turret, "Gun", List.of("WeaponGun"));

    Map<String, LoadoutSlotKind> offered = offered(Map.of());

    assertThat(offered).containsOnlyKeys("Turret", "Turret/Gun");
    assertThat(offered.get("turret/gun")).isEqualTo(LoadoutSlotKind.WEAPON_GUN);
  }

  private @NotNull Map<String, LoadoutSlotKind> offered(@NotNull Map<UUID, String> partTypes) {
    return OfferedSlots.of(LoadoutPortForest.ofShip(ports), partTypes);
  }

  private @NotNull ShipTypeLoadoutPort port(
      @Nullable ShipTypeLoadoutPort parent, @NotNull String name, @NotNull List<String> types) {
    ShipTypeLoadoutPort port = new ShipTypeLoadoutPort();
    port.setId(UUID.randomUUID());
    port.setShipTypeId(SHIP);
    port.setParentId(parent == null ? null : parent.getId());
    port.setName(name);
    port.setTypes(types);
    port.setFlags(List.of());
    port.setPortTags(List.of());
    port.setRequiredTags(List.of());
    ports.add(port);
    return port;
  }
}
