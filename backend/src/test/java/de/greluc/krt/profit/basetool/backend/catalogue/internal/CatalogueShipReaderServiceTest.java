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
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueAttested;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueLoadoutPortFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueShipFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipVehicleKind;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** The bulk read of every ship type and default loadout for the catalogue exchange. */
@ExtendWith(MockitoExtension.class)
class CatalogueShipReaderServiceTest {

  private static final Instant DELETED = Instant.parse("2026-11-01T00:00:00Z");

  @Mock private CatalogueShipFactsRepository ships;
  @Mock private ShipTypeP4kVariantRepository variants;
  @Mock private ShipTypeLoadoutPortRepository ports;
  @Mock private LoadoutItemRepository loadoutItems;

  @InjectMocks private CatalogueShipReaderService service;

  @Test
  void eachColumnCarriesItsOwnAttestedOriginAndAnUnattestedOneIsEncrypted() {
    ShipType row = ship();
    row.setP4kValueOrigins(
        P4kValueOrigins.NONE
            .confirm(
                "class_name", row.getClassName(), row.getClassName(), P4kValueOrigin.UNENCRYPTED)
            .confirm(
                "manufacturer_id",
                row.getManufacturer(),
                row.getManufacturer(),
                P4kValueOrigin.UNENCRYPTED)
            .confirm("mass", row.getMass(), row.getMass(), P4kValueOrigin.ENCRYPTED)
            .confirm(
                "vehicle_kind",
                row.getVehicleKind(),
                row.getVehicleKind(),
                P4kValueOrigin.UNENCRYPTED)
            .confirm("scu", row.getScu(), row.getScu(), P4kValueOrigin.UNENCRYPTED)
            .confirm(
                "item_port_tags",
                row.getItemPortTags(),
                row.getItemPortTags(),
                P4kValueOrigin.UNENCRYPTED));
    when(ships.findAllWithManufacturer()).thenReturn(List.of(row));

    CatalogueShipFacts facts = service.allShips().getFirst();

    assertThat(facts.id()).isEqualTo(row.getId());
    assertThat(facts.p4kUuid()).isEqualTo(row.getP4kUuid());
    assertThat(facts.name()).isEqualTo("Avenger Titan");
    assertThat(facts.className())
        .isEqualTo(new CatalogueAttested<>("AEGS_Avenger_Titan", P4kValueOrigin.UNENCRYPTED));
    assertThat(facts.manufacturerId())
        .isEqualTo(
            new CatalogueAttested<>(row.getManufacturer().getId(), P4kValueOrigin.UNENCRYPTED));
    assertThat(facts.manufacturerP4kUuid()).isEqualTo(row.getManufacturer().getP4kUuid());
    assertThat(facts.vehicleKind())
        .isEqualTo(new CatalogueAttested<>("SPACESHIP", P4kValueOrigin.UNENCRYPTED));
    assertThat(facts.mass()).isEqualTo(new CatalogueAttested<>(45600.0, P4kValueOrigin.ENCRYPTED));
    assertThat(facts.hullHealth())
        .isEqualTo(new CatalogueAttested<>(3500.0, P4kValueOrigin.ENCRYPTED));
    assertThat(facts.size()).isEqualTo(new CatalogueAttested<>(2, P4kValueOrigin.ENCRYPTED));
    assertThat(facts.crewSize()).isEqualTo(new CatalogueAttested<>(1, P4kValueOrigin.ENCRYPTED));
    assertThat(facts.cargoScu())
        .isEqualTo(new CatalogueAttested<>(new BigDecimal("8.000"), P4kValueOrigin.UNENCRYPTED));
    assertThat(facts.cargoContainerScu())
        .isEqualTo(new CatalogueAttested<>(List.of(1.0, 2.0), P4kValueOrigin.ENCRYPTED));
    assertThat(facts.itemPortTags())
        .isEqualTo(new CatalogueAttested<>(List.of("AEGS_Avenger"), P4kValueOrigin.UNENCRYPTED));
    assertThat(facts.requiredItemTags())
        .isEqualTo(new CatalogueAttested<>(null, P4kValueOrigin.ENCRYPTED));
    assertThat(facts.variantOfP4kUuid())
        .isEqualTo(new CatalogueAttested<>(null, P4kValueOrigin.ENCRYPTED));
    assertThat(facts.variantOfId()).isNull();
    assertThat(facts.shown()).isTrue();
  }

  @Test
  void theSourceStateIsReadFromEachSourceColumn() {
    ShipType row = ship();
    row.setHidden(true);
    row.setP4kDeletedAt(DELETED);
    row.setUexDeletedAt(DELETED);
    row.setScwikiSyncedAt(DELETED);
    row.setScwikiDeletedAt(DELETED);
    when(ships.findAllWithManufacturer()).thenReturn(List.of(row));

    CatalogueShipFacts facts = service.allShips().getFirst();

    assertThat(facts.shown()).isFalse();
    assertThat(facts.p4kDeletedAt()).isEqualTo(DELETED);
    assertThat(facts.uexDeletedAt()).isEqualTo(DELETED);
    assertThat(facts.scwikiKnown()).isTrue();
    assertThat(facts.scwikiDeletedAt()).isEqualTo(DELETED);
  }

  @Test
  void aShipWithoutManufacturerHasNoManufacturerValues() {
    ShipType row = ship();
    row.setManufacturer(null);
    when(ships.findAllWithManufacturer()).thenReturn(List.of(row));

    CatalogueShipFacts facts = service.allShips().getFirst();

    assertThat(facts.manufacturerId().value()).isNull();
    assertThat(facts.manufacturerP4kUuid()).isNull();
  }

  @Test
  void aVariantNamesItsBaseByGuidAndByIdWithTheVariantRowsOrigin() {
    ShipType base = ship();
    ShipType variant = ship();
    ShipType unknownBase = ship();
    UUID missing = UUID.randomUUID();
    when(ships.findAllWithManufacturer()).thenReturn(List.of(base, variant, unknownBase));
    when(variants.findAll())
        .thenReturn(
            List.of(
                new ShipTypeP4kVariant(
                    variant.getP4kUuid(), "V", base.getP4kUuid(), P4kValueOrigin.UNENCRYPTED),
                new ShipTypeP4kVariant(unknownBase.getP4kUuid(), "U", missing, null)));

    Map<UUID, CatalogueShipFacts> byId = byId(service.allShips());

    CatalogueShipFacts variantFacts = byId.get(variant.getId());
    assertThat(variantFacts).isNotNull();
    assertThat(variantFacts.variantOfP4kUuid())
        .isEqualTo(new CatalogueAttested<>(base.getP4kUuid(), P4kValueOrigin.UNENCRYPTED));
    assertThat(variantFacts.variantOfId()).isEqualTo(base.getId());
    CatalogueShipFacts unknownFacts = byId.get(unknownBase.getId());
    assertThat(unknownFacts).isNotNull();
    assertThat(unknownFacts.variantOfP4kUuid())
        .isEqualTo(new CatalogueAttested<>(missing, P4kValueOrigin.ENCRYPTED));
    assertThat(unknownFacts.variantOfId()).isNull();
    CatalogueShipFacts baseFacts = byId.get(base.getId());
    assertThat(baseFacts).isNotNull();
    assertThat(baseFacts.variantOfP4kUuid().value()).isNull();
  }

  @Test
  void paintsAreOrderedByTheirGuidThenIdAndAnUnattestedOneIsEncrypted() {
    ShipType row = ship();
    UUID first = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    UUID second = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    UUID itemA = UUID.randomUUID();
    UUID itemB = UUID.randomUUID();
    UUID itemC = UUID.randomUUID();
    when(ships.findAllWithManufacturer()).thenReturn(List.of(row));
    when(ships.findAllPaints())
        .thenReturn(
            List.of(
                new StoredShipPaint(row.getId(), itemC, null, P4kValueOrigin.UNENCRYPTED),
                new StoredShipPaint(row.getId(), itemB, second, null),
                new StoredShipPaint(row.getId(), itemA, first, P4kValueOrigin.UNENCRYPTED),
                new StoredShipPaint(UUID.randomUUID(), itemA, first, P4kValueOrigin.UNENCRYPTED)));

    CatalogueShipFacts facts = service.allShips().getFirst();

    assertThat(facts.paints())
        .containsExactly(
            new CatalogueShipFacts.Paint(itemA, first, P4kValueOrigin.UNENCRYPTED),
            new CatalogueShipFacts.Paint(itemB, second, P4kValueOrigin.ENCRYPTED),
            new CatalogueShipFacts.Paint(itemC, null, P4kValueOrigin.UNENCRYPTED));
  }

  @Test
  void defaultLoadoutPortsArePathedFromTheRootGroupedByShipAndOrderedByPath() {
    UUID ship = UUID.randomUUID();
    UUID other = UUID.randomUUID();
    UUID heldItem = UUID.randomUUID();
    UUID heldGuid = UUID.randomUUID();
    ShipTypeLoadoutPort root = port(ship, null, "hardpoint_weapon", P4kValueOrigin.UNENCRYPTED);
    ShipTypeLoadoutPort child = port(ship, root.getId(), "magazine", null);
    child.setGameItemId(heldItem);
    child.setItemGuid(heldGuid);
    ShipTypeLoadoutPort shield = port(ship, null, "hardpoint_shield", P4kValueOrigin.UNENCRYPTED);
    ShipTypeLoadoutPort elsewhere = port(other, null, "seat", P4kValueOrigin.ENCRYPTED);
    when(ports.findAll()).thenReturn(List.of(child, elsewhere, root, shield));

    Map<UUID, List<CatalogueLoadoutPortFacts>> loadouts = service.defaultLoadouts();

    assertThat(loadouts.get(ship))
        .containsExactly(
            portFacts("hardpoint_shield", null, null, P4kValueOrigin.UNENCRYPTED),
            portFacts("hardpoint_weapon", null, null, P4kValueOrigin.UNENCRYPTED),
            portFacts("hardpoint_weapon/magazine", heldItem, heldGuid, P4kValueOrigin.ENCRYPTED));
    assertThat(loadouts.get(other))
        .containsExactly(portFacts("seat", null, null, P4kValueOrigin.ENCRYPTED));
  }

  private static Map<UUID, CatalogueShipFacts> byId(List<CatalogueShipFacts> all) {
    return all.stream().collect(Collectors.toMap(CatalogueShipFacts::id, Function.identity()));
  }

  private static CatalogueLoadoutPortFacts portFacts(
      String path, @Nullable UUID item, @Nullable UUID guid, P4kValueOrigin origin) {
    return new CatalogueLoadoutPortFacts(
        path,
        1,
        2,
        List.of("WeaponGun"),
        List.of(),
        item,
        guid,
        LoadoutSlotKind.WEAPON_GUN,
        origin);
  }

  private static ShipTypeLoadoutPort port(
      UUID ship, @Nullable UUID parent, String name, @Nullable P4kValueOrigin origin) {
    ShipTypeLoadoutPort port = new ShipTypeLoadoutPort();
    port.setId(UUID.randomUUID());
    port.setShipTypeId(ship);
    port.setParentId(parent);
    port.setName(name);
    port.setMinSize(1);
    port.setMaxSize(2);
    port.setTypes(List.of("WeaponGun"));
    port.setFlags(List.of());
    port.setPortTags(List.of());
    port.setRequiredTags(List.of());
    port.setP4kValueOrigin(origin);
    return port;
  }

  private static ShipType ship() {
    Manufacturer manufacturer = new Manufacturer();
    manufacturer.setId(UUID.randomUUID());
    manufacturer.setP4kUuid(UUID.randomUUID());
    ShipType row = new ShipType();
    row.setId(UUID.randomUUID());
    row.setP4kUuid(UUID.randomUUID());
    row.setName("Avenger Titan");
    row.setClassName("AEGS_Avenger_Titan");
    row.setManufacturer(manufacturer);
    row.setVehicleKind(ShipVehicleKind.SPACESHIP);
    row.setSizeClass(2);
    row.setCrewMax(1);
    row.setMass(45600.0);
    row.setHealth(3500.0);
    row.setScu(new BigDecimal("8.000"));
    row.setCargoContainerScu(List.of(1.0, 2.0));
    row.setItemPortTags(List.of("AEGS_Avenger"));
    return row;
  }
}
