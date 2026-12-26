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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCraftingReferences;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGameTexts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemLoadoutValues;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKindCompleteness;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLoadoutDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLoadoutPortDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPortTypeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipFuel;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipStorePledges;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * Each ship's fuel capacity is the sum of the hydrogen and quantum fuel tanks its default loadout
 * mounts (REQ-P4K-031, REQ-P4K-100).
 */
class P4kShipFuelsTest {

  private static final UUID SHIP = UUID.fromString("10000000-0000-0000-0000-000000000001");
  private static final UUID HYDROGEN = UUID.fromString("20000000-0000-0000-0000-000000000001");
  private static final UUID QUANTUM = UUID.fromString("20000000-0000-0000-0000-000000000002");
  private static final UUID EXTERNAL = UUID.fromString("20000000-0000-0000-0000-000000000003");
  private static final UUID REFINERY = UUID.fromString("20000000-0000-0000-0000-000000000004");
  private static final UUID SEALED = UUID.fromString("20000000-0000-0000-0000-000000000005");
  private static final UUID COOLER = UUID.fromString("20000000-0000-0000-0000-000000000006");
  private static final UUID UNLISTED = UUID.fromString("20000000-0000-0000-0000-000000000009");

  private static final List<P4kItemDto> ITEMS =
      List.of(
          item(HYDROGEN, "FuelTank", new P4kSourced<>(0.8, P4kValueOrigin.UNENCRYPTED)),
          item(QUANTUM, "QuantumFuelTank", new P4kSourced<>(0.3, P4kValueOrigin.UNENCRYPTED)),
          item(EXTERNAL, "ExternalFuelTank", new P4kSourced<>(72.0, P4kValueOrigin.UNENCRYPTED)),
          item(REFINERY, "FuelTank", null),
          item(SEALED, "QuantumFuelTank", P4kSourced.absent()),
          item(COOLER, "Cooler", null));

  @Test
  void theTanksOfTheDefaultLoadout_addUpPerFuel_nestedPortsIncluded_externalTanksLeftOut() {
    P4kShipFuel fuel =
        fuelOf(
            complete(),
            port(HYDROGEN, "FuelTank"),
            port(
                COOLER,
                "Cooler",
                port(HYDROGEN, "FuelTank"),
                port(QUANTUM, "QuantumFuelTank"),
                port(QUANTUM, "QuantumFuelTank")),
            port(EXTERNAL, "ExternalFuelTank"),
            port(REFINERY, "FuelTank"));

    assertThat(fuel)
        .isEqualTo(
            new P4kShipFuel(
                new P4kSourced<>(1.6, P4kValueOrigin.UNENCRYPTED),
                new P4kSourced<>(0.6, P4kValueOrigin.UNENCRYPTED)));
  }

  @Test
  void anEncryptedPort_marksItsTanksFuelEncrypted() {
    P4kShipFuel fuel =
        fuelOf(
            complete(),
            port(HYDROGEN, "FuelTank"),
            new P4kLoadoutPortDto(
                "hardpoint_quantum",
                null,
                null,
                null,
                types("QuantumFuelTank"),
                null,
                null,
                P4kSourced.absent(),
                null,
                null,
                null,
                new P4kSourced<>(QUANTUM.toString(), P4kValueOrigin.UNENCRYPTED),
                null,
                null,
                P4kValueOrigin.ENCRYPTED));

    assertThat(fuel.hydrogenScu().origin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(fuel.quantumScu()).isEqualTo(new P4kSourced<>(0.3, P4kValueOrigin.ENCRYPTED));
  }

  @Test
  void aLoadoutWithoutATankOfOneFuel_leavesThatFuelUnstated() {
    P4kShipFuel fuel = fuelOf(complete(), port(HYDROGEN, "FuelTank"));

    assertThat(fuel.hydrogenScu().value()).isEqualTo(0.8);
    assertThat(fuel.quantumScu()).isEqualTo(P4kSourced.absent());
  }

  @Test
  void anUnresolvedTankPort_leavesTheShipsFuelUnstated() {
    P4kLoadoutPortDto unresolved =
        new P4kLoadoutPortDto(
            "hardpoint_fuel",
            null,
            null,
            null,
            types("FuelTank"),
            null,
            null,
            P4kSourced.absent(),
            null,
            null,
            null,
            P4kSourced.absent(),
            "unknownRecord",
            null,
            P4kValueOrigin.UNENCRYPTED);

    assertThat(fuelOf(complete(), port(HYDROGEN, "FuelTank"), unresolved))
        .isEqualTo(P4kShipFuel.UNSTATED);
  }

  @Test
  void aTankPortWhoseItemCannotBeRead_leavesTheShipsFuelUnstated() {
    P4kLoadoutPortDto unreadable =
        new P4kLoadoutPortDto(
            "hardpoint_fuel",
            null,
            null,
            null,
            types("FuelTank"),
            null,
            null,
            P4kSourced.absent(),
            null,
            null,
            null,
            P4kSourced.missing(P4kGap.UNREADABLE),
            null,
            null,
            P4kValueOrigin.UNENCRYPTED);

    assertThat(fuelOf(complete(), port(HYDROGEN, "FuelTank"), unreadable))
        .isEqualTo(P4kShipFuel.UNSTATED);
  }

  @Test
  void aTankPortHoldingAnUnlistedItem_leavesTheShipsFuelUnstated() {
    assertThat(fuelOf(complete(), port(HYDROGEN, "FuelTank"), port(UNLISTED, "QuantumFuelTank")))
        .isEqualTo(P4kShipFuel.UNSTATED);
  }

  @Test
  void aPortWithoutATypeName_admitsNoTank_andEndsNothing() {
    P4kLoadoutPortDto port = port(UNLISTED, "WeaponGun");
    P4kLoadoutPortDto untyped =
        new P4kLoadoutPortDto(
            port.name(),
            null,
            null,
            null,
            Arrays.asList(null, new P4kPortTypeDto(null, null)),
            null,
            null,
            P4kSourced.absent(),
            null,
            null,
            null,
            port.itemGuid(),
            null,
            List.of(),
            P4kValueOrigin.UNENCRYPTED);

    P4kShipFuel fuel = fuelOf(complete(), port(HYDROGEN, "FuelTank"), untyped);

    assertThat(fuel.hydrogenScu().value()).isEqualTo(0.8);
  }

  @Test
  void aTankWhoseCapacityIsUnreadable_leavesTheShipsFuelUnstated() {
    assertThat(fuelOf(complete(), port(HYDROGEN, "FuelTank"), port(SEALED, "QuantumFuelTank")))
        .isEqualTo(P4kShipFuel.UNSTATED);
  }

  @Test
  void aTankPortHoldingAnItemWhoseTypeIsUnreadable_leavesTheShipsFuelUnstated() {
    P4kItemDto untyped = item(UNLISTED, P4kSourced.missing(P4kGap.UNREADABLE), null);
    P4kCatalogue catalogue = catalogue(complete(), List.of(ITEMS.getFirst(), untyped), ship());

    P4kCatalogue fuelled =
        P4kShipFuels.attach(
            catalogue, loadouts(port(HYDROGEN, "FuelTank"), port(UNLISTED, "FuelTank")));

    assertThat(fuelled.ships().getFirst().fuel()).isEqualTo(P4kShipFuel.UNSTATED);
  }

  @Test
  void aLoadoutThatIsNotWhole_leavesTheShipsFuelUnstated() {
    P4kLoadoutDto loadout =
        new P4kLoadoutDto(
            SHIP.toString(),
            P4kLoadoutDto.SHIP,
            null,
            List.of(port(HYDROGEN, "FuelTank")),
            List.of("ports.types"));

    P4kCatalogue fuelled =
        P4kShipFuels.attach(catalogue(complete(), ITEMS, ship()), action -> action.accept(loadout));

    assertThat(fuelled.ships().getFirst().fuel()).isEqualTo(P4kShipFuel.UNSTATED);
  }

  @Test
  void aLargeSum_keepsItsValue_andOneNoNumberHolds_leavesTheShipsFuelUnstated() {
    assertThat(twice(1e20).hydrogenScu().value()).isEqualTo(2e20);
    assertThat(twice(Double.MAX_VALUE)).isEqualTo(P4kShipFuel.UNSTATED);
  }

  @NotNull
  private static P4kShipFuel twice(double capacity) {
    P4kItemDto tank =
        item(SEALED, "FuelTank", new P4kSourced<>(capacity, P4kValueOrigin.UNENCRYPTED));
    return P4kShipFuels.attach(
            catalogue(complete(), List.of(tank), ship()),
            loadouts(port(SEALED, "FuelTank"), port(SEALED, "FuelTank")))
        .ships()
        .getFirst()
        .fuel();
  }

  @Test
  void anEmptyPortAndAnUnlistedItemOnAnotherPort_doNotMatter() {
    P4kShipFuel fuel =
        fuelOf(
            complete(),
            port(HYDROGEN, "FuelTank"),
            port(null, "FuelTank"),
            port(UNLISTED, "WeaponGun"));

    assertThat(fuel.hydrogenScu().value()).isEqualTo(0.8);
  }

  @Test
  void aCatalogueThatDoesNotListEveryFuelTank_isLeftAsItIs() {
    Map<String, P4kKindCompleteness> partial = new HashMap<>(complete());
    partial.put(
        P4kCatalogue.FUEL_TANKS, new P4kKindCompleteness(P4kKindCompleteness.PARTIAL, null));

    assertThat(fuelOf(partial, port(HYDROGEN, "FuelTank"))).isEqualTo(P4kShipFuel.UNSTATED);
  }

  @Test
  void theSum_isRoundedToTheScaleOfTheCargoColumn() {
    P4kItemDto third =
        item(SEALED, "FuelTank", new P4kSourced<>(1.0 / 3, P4kValueOrigin.UNENCRYPTED));
    P4kCatalogue catalogue = catalogue(complete(), List.of(third), ship());

    P4kCatalogue fuelled =
        P4kShipFuels.attach(
            catalogue, loadouts(port(SEALED, "FuelTank"), port(SEALED, "FuelTank")));

    assertThat(fuelled.ships().getFirst().fuel().hydrogenScu().value()).isEqualTo(0.667);
  }

  @Test
  void aShipWithoutALoadout_keepsItsFuelUnstated_andAnItemLoadoutIsIgnored() {
    P4kCatalogue catalogue = catalogue(complete(), ITEMS, ship());
    P4kCatalogue fuelled =
        P4kShipFuels.attach(
            catalogue,
            action ->
                action.accept(
                    new P4kLoadoutDto(
                        SHIP.toString(),
                        "item",
                        null,
                        List.of(port(HYDROGEN, "FuelTank")),
                        List.of())));

    assertThat(fuelled.ships().getFirst().fuel()).isEqualTo(P4kShipFuel.UNSTATED);
  }

  /**
   * Derives the fuel of the test ship from one loadout.
   *
   * @param completeness the catalogue's completeness
   * @param ports the loadout's top-level ports
   * @return the ship's fuel
   */
  @NotNull
  private static P4kShipFuel fuelOf(
      @NotNull Map<String, P4kKindCompleteness> completeness, @NotNull P4kLoadoutPortDto... ports) {
    P4kCatalogue fuelled =
        P4kShipFuels.attach(catalogue(completeness, ITEMS, ship()), loadouts(ports));
    return fuelled.ships().getFirst().fuel();
  }

  /**
   * Streams one ship loadout of the test ship.
   *
   * @param ports its top-level ports
   * @return the stream
   */
  @NotNull
  private static P4kLoadoutReconciler.LoadoutStream loadouts(@NotNull P4kLoadoutPortDto... ports) {
    return action ->
        action.accept(
            new P4kLoadoutDto(
                SHIP.toString(), P4kLoadoutDto.SHIP, null, List.of(ports), List.of()));
  }

  /**
   * States items, loadouts and fuel tanks complete.
   *
   * @return the completeness per catalogue field
   */
  @NotNull
  private static Map<String, P4kKindCompleteness> complete() {
    P4kKindCompleteness complete = new P4kKindCompleteness(P4kKindCompleteness.COMPLETE, null);
    return Map.of(
        P4kKind.ITEM.getCatalogueField(),
        complete,
        P4kCatalogue.LOADOUTS,
        complete,
        P4kCatalogue.FUEL_TANKS,
        complete);
  }

  /**
   * Builds a catalogue of items and ships.
   *
   * @param completeness the completeness per catalogue field
   * @param items the items
   * @param ship the ship
   * @return the catalogue
   */
  @NotNull
  private static P4kCatalogue catalogue(
      @NotNull Map<String, P4kKindCompleteness> completeness,
      @NotNull List<P4kItemDto> items,
      @NotNull P4kShipDto ship) {
    return new P4kCatalogue(
        new P4kCatalogueHead(null, null, completeness, true),
        List.of(),
        items,
        List.of(ship),
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        P4kShipStorePledges.ABSENT,
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        P4kCraftingReferences.of(List.of(), List.of(), null),
        P4kReputationCatalogue.EMPTY,
        P4kContractCatalogue.EMPTY,
        P4kGameTexts.EMPTY);
  }

  /**
   * Builds the test ship.
   *
   * @return the ship, its fuel unstated
   */
  @NotNull
  private static P4kShipDto ship() {
    return P4kTestShips.bare(SHIP, "KRT_Test_Ship", "Krt Test Ship", "player", null);
  }

  /**
   * Builds an item of an attach type.
   *
   * @param guid the GUID
   * @param type the attach type
   * @param capacity the fuel capacity, or {@code null} for an item without containers
   * @return the item
   */
  @NotNull
  private static P4kItemDto item(
      @NotNull UUID guid, @NotNull String type, @Nullable P4kSourced<Double> capacity) {
    return item(guid, new P4kSourced<>(type, P4kValueOrigin.UNENCRYPTED), capacity);
  }

  @NotNull
  private static P4kItemDto item(
      @NotNull UUID guid, @NotNull P4kSourced<String> type, @Nullable P4kSourced<Double> capacity) {
    return new P4kItemDto(
        guid.toString(),
        "KRT_" + guid,
        null,
        P4kValueOrigin.UNENCRYPTED,
        null,
        null,
        type,
        P4kSourced.absent(),
        P4kSourced.absent(),
        P4kSourced.absent(),
        P4kSourced.absent(),
        P4kSourced.absent(),
        P4kSourced.absent(),
        new P4kSourced<>("player", P4kValueOrigin.UNENCRYPTED),
        null,
        null,
        capacity,
        P4kSourced.missing(P4kGap.UNKNOWN),
        null,
        null,
        null,
        P4kItemLoadoutValues.NONE);
  }

  /**
   * Builds a port that admits one item type.
   *
   * @param occupant the mounted item, or {@code null} for an empty port
   * @param type the item type the port admits
   * @param children the nested ports
   * @return the port
   */
  @NotNull
  private static P4kLoadoutPortDto port(
      @Nullable UUID occupant, @NotNull String type, @NotNull P4kLoadoutPortDto... children) {
    return new P4kLoadoutPortDto(
        "hardpoint_" + type,
        null,
        null,
        null,
        types(type),
        null,
        null,
        P4kSourced.absent(),
        null,
        null,
        null,
        occupant == null
            ? P4kSourced.absent()
            : new P4kSourced<>(occupant.toString(), P4kValueOrigin.UNENCRYPTED),
        null,
        List.of(children),
        P4kValueOrigin.UNENCRYPTED);
  }

  /**
   * Builds a port's type list.
   *
   * @param type the one type
   * @return the list
   */
  @NotNull
  private static List<P4kPortTypeDto> types(@NotNull String type) {
    return List.of(new P4kPortTypeDto(type, null));
  }
}
