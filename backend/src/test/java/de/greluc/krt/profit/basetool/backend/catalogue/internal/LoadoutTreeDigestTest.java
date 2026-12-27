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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoPurpose;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPortEditability;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPortVisibility;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The digest of a loadout port tree covers every stored value of every port, its display names, its
 * origin and its place in the tree, and nothing the import draws at random (REQ-P4K-040,
 * REQ-P4K-085, REQ-P4K-101).
 */
class LoadoutTreeDigestTest {

  /**
   * The ship port fields the digest leaves out: the row id, which the import draws at random, and
   * the ship type, which owns the digest.
   */
  private static final Set<String> LEFT_OUT = Set.of("id", "shipTypeId");

  /** The item port fields the digest leaves out: the row id and the item that owns the digest. */
  private static final Set<String> ITEM_LEFT_OUT = Set.of("id", "ownerItemId");

  /** A change of each field every port has, made to the nested port of {@link #tree}. */
  private static final Map<String, Consumer<LoadoutPortColumns>> CHANGES =
      Map.ofEntries(
          entry("parentId", port -> port.setParentId(null)),
          entry("position", port -> port.setPosition(1)),
          entry("name", port -> port.setName("hardpoint_class_3")),
          entry("minSize", port -> port.setMinSize(null)),
          entry("maxSize", port -> port.setMaxSize(3)),
          entry("types", port -> port.setTypes(List.of("WeaponGun"))),
          entry("flags", port -> port.setFlags(List.of())),
          entry(
              "mountEditability", port -> port.setMountEditability(P4kPortEditability.CONFLICTING)),
          entry("mountSwapOnly", port -> port.setMountSwapOnly(true)),
          entry("visibility", port -> port.setVisibility(P4kPortVisibility.INVISIBLE)),
          entry(
              "visibilityValueOrigin",
              port -> port.setVisibilityValueOrigin(P4kValueOrigin.UNENCRYPTED)),
          entry("portTags", port -> port.setPortTags(List.of("$AEGS_Avenger_Base"))),
          entry("requiredTags", port -> port.setRequiredTags(List.of("Paint_Avenger"))),
          entry("displayNameKey", port -> port.setDisplayNameKey(null)),
          entry("displayNameEn", port -> port.setDisplayNameEn("Gun Slot")),
          entry("displayNameDe", port -> port.setDisplayNameDe(null)),
          entry("source", port -> port.setSource(LoadoutPortSource.LOADOUT)),
          entry("itemGuid", port -> port.setItemGuid(null)),
          entry("itemUnresolved", port -> port.setItemUnresolved(true)),
          entry("gameItemId", port -> port.setGameItemId(UUID.randomUUID())),
          entry("p4kValueOrigin", port -> port.setP4kValueOrigin(P4kValueOrigin.ENCRYPTED)));

  /** A change of each field only a ship's port has. */
  private static final Map<String, Consumer<ShipTypeLoadoutPort>> SHIP_CHANGES =
      Map.of(
          "cargoPurpose",
          port -> port.setCargoPurpose(CargoPurpose.CRAFTING),
          "cargoPurposeValueOrigin",
          port -> port.setCargoPurposeValueOrigin(P4kValueOrigin.UNENCRYPTED));

  /** The default item of the nested port. */
  private static final UUID ITEM_GUID = UUID.fromString("df89e9ca-8a11-477c-8abd-f4837a277dbe");

  /** The item row of the nested port. */
  private static final UUID ITEM_ROW = UUID.fromString("1f4d2c8e-6a3b-4f1e-9d27-5c0b8e7a6d13");

  /**
   * Builds one port with a fresh id.
   *
   * @param factory builds an empty port of its owner
   * @param parent the parent port, or {@code null} for a top-level port
   * @param name the port name
   * @param <P> the port type
   * @return the port
   */
  private static <P extends LoadoutPortColumns> @NotNull P port(
      @NotNull Supplier<P> factory, @Nullable P parent, @NotNull String name) {
    P port = factory.get();
    port.setId(UUID.randomUUID());
    port.setParentId(parent == null ? null : parent.getId());
    port.setPosition(0);
    port.setName(name);
    port.setTypes(List.of());
    port.setFlags(List.of());
    port.setPortTags(List.of());
    port.setRequiredTags(List.of());
    return port;
  }

  /**
   * Builds the nose tree: a gimbal port holding a gun port, the second with every value set and
   * named in both languages.
   *
   * @param factory builds an empty port of the tree's owner
   * @param change a change made to the gun port
   * @param <P> the port type
   * @return the ports in write order
   */
  private static <P extends LoadoutPortColumns> @NotNull List<P> tree(
      @NotNull Supplier<P> factory, @NotNull Consumer<? super P> change) {
    P nose = port(factory, null, "hardpoint_weapon_class2_nose");
    P gun = port(factory, nose, "hardpoint_class_2");
    gun.setMinSize(1);
    gun.setMaxSize(2);
    gun.setTypes(List.of("WeaponGun.Gun"));
    gun.setFlags(List.of("uneditable"));
    gun.setMountEditability(P4kPortEditability.UNEDITABLE);
    gun.setMountSwapOnly(false);
    gun.setVisibility(P4kPortVisibility.VISIBLE);
    gun.setVisibilityValueOrigin(P4kValueOrigin.ENCRYPTED);
    gun.setPortTags(List.of());
    gun.setRequiredTags(List.of());
    gun.setDisplayNameKey("@itemport_slot");
    gun.setDisplayNameEn("Weapon Slot");
    gun.setDisplayNameDe("Waffenplatz");
    gun.setSource(LoadoutPortSource.OVERRIDE);
    gun.setItemGuid(ITEM_GUID);
    gun.setGameItemId(ITEM_ROW);
    gun.setP4kValueOrigin(P4kValueOrigin.UNENCRYPTED);
    change.accept(gun);
    return List.of(nose, gun);
  }

  /**
   * Builds the nose tree of a ship type.
   *
   * @param change a change made to the gun port
   * @return the ports in write order
   */
  private static @NotNull List<ShipTypeLoadoutPort> shipTree(
      @NotNull Consumer<? super ShipTypeLoadoutPort> change) {
    UUID shipTypeId = UUID.randomUUID();
    return tree(
        () -> {
          ShipTypeLoadoutPort port = new ShipTypeLoadoutPort();
          port.setShipTypeId(shipTypeId);
          return port;
        },
        change);
  }

  /**
   * Builds the nose tree of an item.
   *
   * @param change a change made to the gun port
   * @return the ports in write order
   */
  private static @NotNull List<GameItemLoadoutPort> itemTree(
      @NotNull Consumer<? super GameItemLoadoutPort> change) {
    UUID ownerItemId = UUID.randomUUID();
    return tree(
        () -> {
          GameItemLoadoutPort port = new GameItemLoadoutPort();
          port.setOwnerItemId(ownerItemId);
          return port;
        },
        change);
  }

  /**
   * Returns the digest of a ship type's nose tree after one change.
   *
   * @param change the change made to the gun port
   * @return the digest
   */
  private static byte @NotNull [] digest(@NotNull Consumer<? super ShipTypeLoadoutPort> change) {
    return LoadoutTreeDigest.of(shipTree(change));
  }

  /**
   * Returns the digest of an item's nose tree after one change.
   *
   * @param change the change made to the gun port
   * @return the digest
   */
  private static byte @NotNull [] itemDigest(
      @NotNull Consumer<? super GameItemLoadoutPort> change) {
    return LoadoutTreeDigest.of(itemTree(change));
  }

  /**
   * Names the instance fields of a port type and its superclasses.
   *
   * @param type the port type
   * @return the field names
   */
  private static @NotNull Set<String> fields(@NotNull Class<?> type) {
    Set<String> fields = new HashSet<>();
    for (Class<?> current = type; current != Object.class; current = current.getSuperclass()) {
      Arrays.stream(current.getDeclaredFields())
          .filter(field -> !field.isSynthetic() && !Modifier.isStatic(field.getModifiers()))
          .map(Field::getName)
          .forEach(fields::add);
    }
    return fields;
  }

  /**
   * Names the fields every port has that the digest covers, for the parameterized tests.
   *
   * @return the field names
   */
  static @NotNull Stream<String> coveredFields() {
    return CHANGES.keySet().stream().sorted();
  }

  @Test
  void everyFieldOfAShipPortIsCoveredOrDeliberatelyLeftOut() {
    Set<String> known = new HashSet<>(CHANGES.keySet());
    known.addAll(SHIP_CHANGES.keySet());
    known.addAll(LEFT_OUT);

    assertThat(fields(ShipTypeLoadoutPort.class)).isEqualTo(known);
  }

  @Test
  void everyFieldOfAnItemPortIsCoveredOrDeliberatelyLeftOut() {
    Set<String> known = new HashSet<>(CHANGES.keySet());

    known.addAll(ITEM_LEFT_OUT);

    assertThat(fields(GameItemLoadoutPort.class)).isEqualTo(known);
  }

  @ParameterizedTest
  @MethodSource("coveredFields")
  void aChangeOfACoveredFieldChangesTheDigest(String field) {
    assertThat(digest(CHANGES.get(field))).isNotEqualTo(digest(_ -> {}));
    assertThat(itemDigest(CHANGES.get(field))).isNotEqualTo(itemDigest(_ -> {}));
  }

  @Test
  void aChangeOfAFieldOnlyShipPortsHaveChangesTheDigest() {
    assertThat(SHIP_CHANGES.values())
        .allSatisfy(change -> assertThat(digest(change)).isNotEqualTo(digest(_ -> {})));
  }

  @Test
  void freshRowIdsAndAnotherOwnerKeepTheDigest() {
    byte[] first = LoadoutTreeDigest.of(shipTree(_ -> {}));
    byte[] second = LoadoutTreeDigest.of(shipTree(_ -> {}));
    byte[] firstItem = LoadoutTreeDigest.of(itemTree(_ -> {}));
    byte[] secondItem = LoadoutTreeDigest.of(itemTree(_ -> {}));

    assertThat(second).isEqualTo(first).hasSize(32);
    assertThat(secondItem).isEqualTo(firstItem).hasSize(32);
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
    assertThat(
            digest(port -> {
              port.setDisplayNameEn("Slot");
              port.setDisplayNameDe(null);
            }))
        .isNotEqualTo(
            digest(port -> {
              port.setDisplayNameEn(null);
              port.setDisplayNameDe("Slot");
            }));
  }

  @Test
  void aParentAfterItsChildIsRefused() {
    List<ShipTypeLoadoutPort> ports = shipTree(_ -> {});
    List<GameItemLoadoutPort> itemPorts = itemTree(_ -> {});

    assertThatThrownBy(() -> LoadoutTreeDigest.of(List.of(ports.get(1), ports.get(0))))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> LoadoutTreeDigest.of(List.of(itemPorts.get(1), itemPorts.get(0))))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
