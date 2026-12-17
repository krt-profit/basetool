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

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** A loadout tree's ports carry their path from the owner and are found by it (REQ-P4K-103). */
class LoadoutPortForestTest {

  /**
   * Builds one stored ship port.
   *
   * @param parent the parent port, or {@code null} for a top-level port
   * @param position the place among its siblings
   * @param name the port name
   * @param flags the port flags
   * @return the port
   */
  private static @NotNull ShipTypeLoadoutPort port(
      @Nullable ShipTypeLoadoutPort parent,
      int position,
      @NotNull String name,
      @NotNull List<String> flags) {
    ShipTypeLoadoutPort port = new ShipTypeLoadoutPort();
    port.setId(UUID.randomUUID());
    port.setParentId(parent == null ? null : parent.getId());
    port.setPosition(position);
    port.setName(name);
    port.setTypes(List.of("WeaponGun.Gun"));
    port.setFlags(flags);
    port.setPortTags(List.of());
    port.setRequiredTags(List.of());
    return port;
  }

  /**
   * A port's view in the test: its path and its nested ports' views.
   *
   * @param path the port's path
   * @param nested the nested ports' views
   */
  private record View(@NotNull String path, @NotNull List<View> nested) {}

  @Test
  void eachShownPort_carriesTheNamesFromTheOwnerDown() {
    ShipTypeLoadoutPort turret = port(null, 1, "turret_top", List.of());
    ShipTypeLoadoutPort nose = port(null, 0, "hardpoint_nose", List.of());
    ShipTypeLoadoutPort left = port(turret, 0, "gun_left", List.of());
    ShipTypeLoadoutPort hidden = port(turret, 1, "gun_hidden", List.of("invisible"));

    List<View> shown =
        LoadoutPortForest.shown(
            List.of(left, turret, hidden, nose), (_, path, nested) -> new View(path, nested));

    assertThat(shown)
        .containsExactly(
            new View("hardpoint_nose", List.of()),
            new View("turret_top", List.of(new View("turret_top/gun_left", List.of()))));
  }

  @Test
  void aPathFindsItsPort_ignoringCase_hiddenOnesIncluded_andAnUnknownOneNothing() {
    ShipTypeLoadoutPort turret = port(null, 0, "turret_top", List.of());
    ShipTypeLoadoutPort hidden = port(turret, 0, "gun_hidden", List.of("invisible"));
    List<ShipTypeLoadoutPort> ports = List.of(hidden, turret);

    assertThat(LoadoutPortForest.find(ports, "TURRET_TOP/Gun_Hidden")).contains(hidden);
    assertThat(LoadoutPortForest.find(ports, "turret_top")).contains(turret);
    assertThat(LoadoutPortForest.find(ports, "gun_hidden")).isEmpty();
  }
}
