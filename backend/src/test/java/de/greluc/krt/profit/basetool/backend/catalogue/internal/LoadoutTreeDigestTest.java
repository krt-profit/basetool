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

import static java.util.Map.entry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The digest of a loadout port tree covers every stored value of every port, its origin and its
 * place in the tree, and nothing the import draws at random (REQ-P4K-040, REQ-P4K-085).
 */
class LoadoutTreeDigestTest {

  /**
   * The port fields the digest leaves out: the row id, which the import draws at random, and the
   * ship type, which owns the digest.
   */
  private static final Set<String> LEFT_OUT = Set.of("id", "shipTypeId");

  /** A change of each field the digest covers, made to the nested port of {@link #tree}. */
  private static final Map<String, Consumer<ShipTypeLoadoutPort>> CHANGES =
      Map.ofEntries(
          entry("parentId", port -> port.setParentId(null)),
          entry("position", port -> port.setPosition(1)),
          entry("name", port -> port.setName("hardpoint_class_3")),
          entry("minSize", port -> port.setMinSize(null)),
          entry("maxSize", port -> port.setMaxSize(3)),
          entry("types", port -> port.setTypes(List.of("WeaponGun"))),
          entry("flags", port -> port.setFlags(List.of())),
          entry("requiredTags", port -> port.setRequiredTags(List.of("Paint_Avenger"))),
          entry("displayNameKey", port -> port.setDisplayNameKey(null)),
          entry("source", port -> port.setSource(ShipLoadoutPortSource.LOADOUT)),
          entry("itemGuid", port -> port.setItemGuid(null)),
          entry("gameItemId", port -> port.setGameItemId(UUID.randomUUID())),
          entry("p4kValueOrigin", port -> port.setP4kValueOrigin(P4kValueOrigin.ENCRYPTED)));

  /** The default item of the nested port. */
  private static final UUID ITEM_GUID = UUID.fromString("df89e9ca-8a11-477c-8abd-f4837a277dbe");

  /** The item row of the nested port. */
  private static final UUID ITEM_ROW = UUID.fromString("1f4d2c8e-6a3b-4f1e-9d27-5c0b8e7a6d13");

  /**
   * Builds one port with fresh ids.
   *
   * @param shipTypeId the ship type
   * @param parent the parent port, or {@code null} for a top-level port
   * @param name the port name
   * @return the port
   */
  private static @NotNull ShipTypeLoadoutPort port(
      @NotNull UUID shipTypeId, @Nullable ShipTypeLoadoutPort parent, @NotNull String name) {
    ShipTypeLoadoutPort port = new ShipTypeLoadoutPort();
    port.setId(UUID.randomUUID());
    port.setShipTypeId(shipTypeId);
    port.setParentId(parent == null ? null : parent.getId());
    port.setPosition(0);
    port.setName(name);
    port.setTypes(List.of());
    port.setFlags(List.of());
    port.setRequiredTags(List.of());
    return port;
  }

  /**
   * Builds the nose tree: a gimbal port holding a gun port, the second with every value set.
   *
   * @param shipTypeId the ship type
   * @param change a change made to the gun port
   * @return the ports in write order
   */
  private static @NotNull List<ShipTypeLoadoutPort> tree(
      @NotNull UUID shipTypeId, @NotNull Consumer<ShipTypeLoadoutPort> change) {
    ShipTypeLoadoutPort nose = port(shipTypeId, null, "hardpoint_weapon_class2_nose");
    ShipTypeLoadoutPort gun = port(shipTypeId, nose, "hardpoint_class_2");
    gun.setMinSize(1);
    gun.setMaxSize(2);
    gun.setTypes(List.of("WeaponGun.Gun"));
    gun.setFlags(List.of("uneditable"));
    gun.setRequiredTags(List.of());
    gun.setDisplayNameKey("@itemport_slot");
    gun.setSource(ShipLoadoutPortSource.OVERRIDE);
    gun.setItemGuid(ITEM_GUID);
    gun.setGameItemId(ITEM_ROW);
    gun.setP4kValueOrigin(P4kValueOrigin.UNENCRYPTED);
    change.accept(gun);
    return List.of(nose, gun);
  }

  /**
   * Returns the digest of the nose tree after one change.
   *
   * @param change the change made to the gun port
   * @return the digest
   */
  private static byte @NotNull [] digest(@NotNull Consumer<ShipTypeLoadoutPort> change) {
    return LoadoutTreeDigest.of(tree(UUID.randomUUID(), change));
  }

  /**
   * Names the fields the digest covers, for the parameterized test.
   *
   * @return the field names
   */
  static @NotNull Stream<String> coveredFields() {
    return CHANGES.keySet().stream().sorted();
  }

  @Test
  void everyFieldOfAPortIsCoveredOrDeliberatelyLeftOut() {
    Set<String> fields =
        Arrays.stream(ShipTypeLoadoutPort.class.getDeclaredFields())
            .filter(field -> !field.isSynthetic() && !Modifier.isStatic(field.getModifiers()))
            .map(Field::getName)
            .collect(Collectors.toSet());
    Set<String> known = new HashSet<>(CHANGES.keySet());
    known.addAll(LEFT_OUT);

    assertThat(fields).isEqualTo(known);
  }

  @ParameterizedTest
  @MethodSource("coveredFields")
  void aChangeOfACoveredFieldChangesTheDigest(String field) {
    assertThat(digest(CHANGES.get(field))).isNotEqualTo(digest(_ -> {}));
  }

  @Test
  void freshRowIdsAndAnotherShipTypeKeepTheDigest() {
    byte[] first = LoadoutTreeDigest.of(tree(UUID.randomUUID(), _ -> {}));
    byte[] second = LoadoutTreeDigest.of(tree(UUID.randomUUID(), _ -> {}));

    assertThat(second).isEqualTo(first).hasSize(32);
  }

  @Test
  void neighbouringValuesDoNotRunIntoEachOther() {
    assertThat(digest(port -> port.setTypes(List.of("Weapon", "Gun"))))
        .isNotEqualTo(digest(port -> port.setTypes(List.of("WeaponGun"))));
    assertThat(
            digest(port -> {
              port.setTypes(List.of("uneditable"));
              port.setFlags(List.of());
            }))
        .isNotEqualTo(
            digest(port -> {
              port.setTypes(List.of());
              port.setFlags(List.of("uneditable"));
            }));
    assertThat(digest(port -> port.setDisplayNameKey("")))
        .isNotEqualTo(digest(port -> port.setDisplayNameKey(null)));
  }

  @Test
  void aParentAfterItsChildIsRefused() {
    List<ShipTypeLoadoutPort> ports = tree(UUID.randomUUID(), _ -> {});

    assertThatThrownBy(() -> LoadoutTreeDigest.of(List.of(ports.get(1), ports.get(0))))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
