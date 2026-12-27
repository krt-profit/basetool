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
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoPurpose;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutPort;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPortVisibility;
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

  /**
   * Builds the views of the shown ports.
   *
   * @param ports the stored ports
   * @return the views
   */
  private static @NotNull List<View> views(@NotNull List<ShipTypeLoadoutPort> ports) {
    return LoadoutPortForest.view(
        LoadoutPortForest.ofShip(ports),
        LoadoutPort::shown,
        (_, path, nested) -> new View(path, nested));
  }

  @Test
  void eachShownPort_carriesTheNamesFromTheOwnerDown() {
    ShipTypeLoadoutPort turret = port(null, 1, "turret_top", List.of());
    ShipTypeLoadoutPort nose = port(null, 0, "hardpoint_nose", List.of());
    ShipTypeLoadoutPort left = port(turret, 0, "gun_left", List.of());
    ShipTypeLoadoutPort hidden = port(turret, 1, "gun_hidden", List.of("invisible"));

    List<View> shown = views(List.of(left, turret, hidden, nose));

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

    assertThat(found(ports, "TURRET_TOP/Gun_Hidden")).containsExactly("gun_hidden");
    assertThat(found(ports, "turret_top")).containsExactly("turret_top");
    assertThat(found(ports, "gun_hidden")).isEmpty();
  }

  @Test
  void aHiddenPortOfTheSixTypes_isShown_withTheVisiblePortsBelowIt_unlessItIsFixed() {
    ShipTypeLoadoutPort radar = port(null, 0, "radar", List.of("invisible"));
    radar.setTypes(List.of("Radar.MidRangeRadar"));
    ShipTypeLoadoutPort below = port(radar, 0, "below", List.of());
    ShipTypeLoadoutPort hiddenBelow = port(radar, 1, "hidden_below", List.of("invisible"));
    ShipTypeLoadoutPort fixed = port(null, 1, "cooler", List.of("invisible", "uneditable"));
    fixed.setTypes(List.of("Cooler"));
    ShipTypeLoadoutPort gun = port(null, 2, "gun", List.of("invisible"));

    assertThat(views(List.of(radar, below, hiddenBelow, fixed, gun)))
        .containsExactly(new View("radar", List.of(new View("radar/below", List.of()))));
  }

  @Test
  void whetherAPortIsHidden_followsTheStatedVisibility_elseTheFlagInAnyCase() {
    ShipTypeLoadoutPort stated = port(null, 0, "stated", List.of());
    stated.setVisibility(P4kPortVisibility.INVISIBLE);
    ShipTypeLoadoutPort shown = port(null, 1, "shown", List.of("invisible"));
    shown.setVisibility(P4kPortVisibility.VISIBLE);
    ShipTypeLoadoutPort unspecified = port(null, 2, "unspecified", List.of("invisible"));
    unspecified.setVisibility(P4kPortVisibility.UNSPECIFIED);
    ShipTypeLoadoutPort flagged = port(null, 3, "flagged", List.of("InVisible"));

    assertThat(LoadoutPortForest.ofShip(List.of(stated, shown, unspecified, flagged)))
        .extracting(LoadoutPort::name, LoadoutPort::hidden)
        .containsExactly(
            tuple("stated", true),
            tuple("shown", false),
            tuple("unspecified", false),
            tuple("flagged", true));
  }

  @Test
  void portsOfOnePath_areAllFoundAndMarked_andTheOthersNot() {
    ShipTypeLoadoutPort first = port(null, 0, "wing", List.of());
    ShipTypeLoadoutPort second = port(null, 1, "Wing", List.of());
    ShipTypeLoadoutPort nose = port(null, 2, "nose", List.of());
    ShipTypeLoadoutPort own = port(first, 0, "left", List.of());
    ShipTypeLoadoutPort twin = port(first, 1, "gun", List.of());
    ShipTypeLoadoutPort cousin = port(second, 0, "gun", List.of());
    List<ShipTypeLoadoutPort> ports = List.of(first, second, nose, own, twin, cousin);

    assertThat(found(ports, "WING")).containsExactly("wing", "Wing");
    assertThat(LoadoutPortForest.ofShip(ports))
        .extracting(LoadoutPort::name, LoadoutPort::pathShared)
        .containsExactly(tuple("wing", true), tuple("Wing", true), tuple("nose", false));
    assertThat(LoadoutPortForest.ofShip(ports).getFirst().ports())
        .extracting(LoadoutPort::name, LoadoutPort::pathShared)
        .containsExactly(tuple("left", false), tuple("gun", true));
  }

  @Test
  void aPortTellsWhatTheShipUsesItsCargoGridFor_andNothingWhenItIsNotStated() {
    ShipTypeLoadoutPort hold = port(null, 0, "hold", List.of());
    hold.setCargoPurpose(CargoPurpose.FREIGHT);
    ShipTypeLoadoutPort bench = port(null, 1, "bench", List.of());
    ShipTypeLoadoutPort storage = port(bench, 0, "storage", List.of());
    storage.setCargoPurpose(CargoPurpose.CRAFTING);

    List<LoadoutPort> tree = LoadoutPortForest.ofShip(List.of(hold, bench, storage));

    assertThat(tree)
        .extracting(LoadoutPort::name, LoadoutPort::cargoPurpose)
        .containsExactly(tuple("hold", CargoPurpose.FREIGHT), tuple("bench", null));
    assertThat(tree.getLast().ports())
        .extracting(LoadoutPort::cargoPurpose)
        .containsExactly(CargoPurpose.CRAFTING);
  }

  @Test
  void onlyAShipsTopLevelPort_isTheVehiclesOwn() {
    ShipTypeLoadoutPort turret = port(null, 0, "turret", List.of());
    ShipTypeLoadoutPort gun = port(turret, 0, "gun", List.of());
    GameItemLoadoutPort mounted = new GameItemLoadoutPort();
    mounted.setId(UUID.randomUUID());
    mounted.setName("gun");
    mounted.setTypes(List.of());
    mounted.setFlags(List.of());
    mounted.setPortTags(List.of());
    mounted.setRequiredTags(List.of());

    LoadoutPort top = LoadoutPortForest.ofShip(List.of(turret, gun)).getFirst();

    assertThat(top.vehiclePort()).isTrue();
    assertThat(top.ports().getFirst().vehiclePort()).isFalse();
    assertThat(LoadoutPortForest.ofItem(List.of(mounted)).getFirst().vehiclePort()).isFalse();
  }

  /**
   * Finds the ports of a path.
   *
   * @param ports the stored ports
   * @param path the path
   * @return the names of the ports found
   */
  private static @NotNull List<String> found(
      @NotNull List<ShipTypeLoadoutPort> ports, @NotNull String path) {
    return LoadoutPortForest.at(LoadoutPortForest.ofShip(ports), path).stream()
        .map(LoadoutPort::name)
        .toList();
  }
}
