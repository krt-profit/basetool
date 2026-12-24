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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueAttested;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueItemFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueItemMountFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueItemPortFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueItemStatValue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueLoadoutPortFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatSource;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipComponentClass;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** The bulk read of every game item for the catalogue exchange (REQ-CATX-013). */
@ExtendWith(MockitoExtension.class)
class CatalogueItemReaderServiceTest {

  private static final Instant UNOBTAINABLE = Instant.parse("2026-10-01T00:00:00Z");

  @Mock private CatalogueItemFactsRepository items;
  @Mock private GameItemLoadoutPortRepository ports;
  @Mock private GameItemDefaultMountRepository mounts;
  @Mock private GameItemPortRepository declaredPorts;
  @Mock private GameItemTagsRepository tags;
  @Mock private LoadoutItemRepository loadoutItems;

  @InjectMocks private CatalogueItemReaderService service;

  @Test
  void eachColumnCarriesItsOwnAttestedOriginAndAnUnattestedOneIsEncrypted() {
    GameItem row = item();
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
                "item_class", row.getItemClass(), row.getItemClass(), P4kValueOrigin.UNENCRYPTED)
            .confirm("wiki_type", "Other", "Other", P4kValueOrigin.UNENCRYPTED));
    stub(row);

    CatalogueItemFacts facts = service.allItems().getFirst();

    assertThat(facts.id()).isEqualTo(row.getId());
    assertThat(facts.p4kUuid()).isEqualTo(row.getP4kUuid());
    assertThat(facts.className())
        .isEqualTo(new CatalogueAttested<>("COOL_AEGS_S01", P4kValueOrigin.UNENCRYPTED));
    assertThat(facts.manufacturerId())
        .isEqualTo(
            new CatalogueAttested<>(row.getManufacturer().getId(), P4kValueOrigin.UNENCRYPTED));
    assertThat(facts.manufacturerP4kUuid()).isEqualTo(row.getManufacturer().getP4kUuid());
    assertThat(facts.mass()).isEqualTo(new CatalogueAttested<>(42.0, P4kValueOrigin.ENCRYPTED));
    assertThat(facts.itemClass())
        .isEqualTo(new CatalogueAttested<>("MILITARY", P4kValueOrigin.UNENCRYPTED));
    assertThat(facts.type()).isEqualTo(new CatalogueAttested<>("Cooler", P4kValueOrigin.ENCRYPTED));
    assertThat(facts.name()).isEqualTo(new CatalogueAttested<>("Bracer", P4kValueOrigin.ENCRYPTED));
    assertThat(facts.size()).isEqualTo(new CatalogueAttested<>(1, P4kValueOrigin.ENCRYPTED));
    assertThat(facts.grade()).isEqualTo(new CatalogueAttested<>("C", P4kValueOrigin.ENCRYPTED));
    assertThat(facts.subType()).isEqualTo(new CatalogueAttested<>(null, P4kValueOrigin.ENCRYPTED));
    assertThat(facts.kind()).isEqualTo("VEHICLE_ITEM");
    assertThat(facts.unobtainableSince()).isEqualTo(UNOBTAINABLE);
  }

  @Test
  void anItemWithoutManufacturerHasNoManufacturerValues() {
    GameItem row = item();
    row.setManufacturer(null);
    stub(row);

    CatalogueItemFacts facts = service.allItems().getFirst();

    assertThat(facts.manufacturerId().value()).isNull();
    assertThat(facts.manufacturerP4kUuid()).isNull();
  }

  @Test
  void statsKeepTheirOwnOriginAndAWikiOrUnattestedValueIsEncrypted() {
    GameItem row = item();
    stub(row);
    UUID other = UUID.randomUUID();
    when(items.findAllStats())
        .thenReturn(
            List.of(
                new StoredItemStat(
                    row.getId(),
                    BlueprintStatProperty.WEAPON_DAMAGE,
                    12.5,
                    GameItemStatSource.P4K,
                    P4kValueOrigin.UNENCRYPTED),
                new StoredItemStat(
                    row.getId(),
                    BlueprintStatProperty.HEALTH_MAX_HEALTH,
                    900.0,
                    GameItemStatSource.P4K,
                    null),
                new StoredItemStat(
                    row.getId(),
                    BlueprintStatProperty.WEAPON_FIRE_RATE,
                    600.0,
                    GameItemStatSource.SCWIKI,
                    P4kValueOrigin.UNENCRYPTED),
                new StoredItemStat(
                    other,
                    BlueprintStatProperty.WEAPON_DAMAGE,
                    1.0,
                    GameItemStatSource.P4K,
                    P4kValueOrigin.UNENCRYPTED)));

    CatalogueItemFacts facts = service.allItems().getFirst();

    assertThat(facts.stats())
        .containsExactly(
            new CatalogueItemStatValue("HEALTH_MAX_HEALTH", 900.0, "P4K", P4kValueOrigin.ENCRYPTED),
            new CatalogueItemStatValue("WEAPON_DAMAGE", 12.5, "P4K", P4kValueOrigin.UNENCRYPTED),
            new CatalogueItemStatValue(
                "WEAPON_FIRE_RATE", 600.0, "SCWIKI", P4kValueOrigin.ENCRYPTED));
  }

  @Test
  void itemFactsJoinTheStats_orderedByProperty_withTheP4kAsSourceAndTheirOwnOrigin() {
    GameItem row = item();
    stub(row);
    when(items.findAllStats())
        .thenReturn(
            List.of(
                new StoredItemStat(
                    row.getId(),
                    BlueprintStatProperty.SHIELD_MAX_HEALTH,
                    3000.0,
                    GameItemStatSource.P4K,
                    P4kValueOrigin.UNENCRYPTED)));
    when(items.findAllFacts())
        .thenReturn(
            List.of(
                new StoredItemFact(
                    row.getId(), GameItemFact.SHIELD_MAX_REGEN, 50.0, P4kValueOrigin.ENCRYPTED),
                new StoredItemFact(
                    row.getId(), GameItemFact.SHIELD_DECAY_RATIO, 0.0, P4kValueOrigin.UNENCRYPTED),
                new StoredItemFact(
                    UUID.randomUUID(),
                    GameItemFact.SHIELD_MAX_REGEN,
                    1.0,
                    P4kValueOrigin.UNENCRYPTED)));

    CatalogueItemFacts facts = service.allItems().getFirst();

    assertThat(facts.stats())
        .containsExactly(
            new CatalogueItemStatValue(
                "SHIELD_DECAY_RATIO", 0.0, "P4K", P4kValueOrigin.UNENCRYPTED),
            new CatalogueItemStatValue(
                "SHIELD_MAX_HEALTH", 3000.0, "P4K", P4kValueOrigin.UNENCRYPTED),
            new CatalogueItemStatValue("SHIELD_MAX_REGEN", 50.0, "P4K", P4kValueOrigin.ENCRYPTED));
  }

  @Test
  void loadoutPortsArePathedFromTheRootAndOrderedByPath() {
    GameItem row = item();
    stub(row);
    UUID heldItem = UUID.randomUUID();
    UUID heldGuid = UUID.randomUUID();
    GameItemLoadoutPort root =
        port(row.getId(), null, "hardpoint_weapon", P4kValueOrigin.UNENCRYPTED);
    GameItemLoadoutPort child = port(row.getId(), root.getId(), "magazine", null);
    child.setGameItemId(heldItem);
    child.setItemGuid(heldGuid);
    GameItemLoadoutPort another = port(row.getId(), null, "battery", P4kValueOrigin.ENCRYPTED);
    when(ports.findAll()).thenReturn(List.of(child, root, another));

    CatalogueItemFacts facts = service.allItems().getFirst();

    assertThat(facts.defaultLoadout())
        .containsExactly(
            new CatalogueLoadoutPortFacts(
                "battery",
                1,
                2,
                List.of("Battery"),
                List.of(),
                null,
                null,
                null,
                P4kValueOrigin.ENCRYPTED),
            new CatalogueLoadoutPortFacts(
                "hardpoint_weapon",
                1,
                2,
                List.of("Battery"),
                List.of(),
                null,
                null,
                null,
                P4kValueOrigin.UNENCRYPTED),
            new CatalogueLoadoutPortFacts(
                "hardpoint_weapon/magazine",
                1,
                2,
                List.of("Battery"),
                List.of(),
                heldItem,
                heldGuid,
                null,
                P4kValueOrigin.ENCRYPTED));
  }

  @Test
  void aPortSaysWhichSlotItIsAndADeclaredPortFollowsTheLoadoutPortOfItsName() {
    GameItem row = item();
    stub(row);
    UUID cooler = UUID.randomUUID();
    GameItemLoadoutPort gun =
        port(row.getId(), null, "Hardpoint_Weapon", P4kValueOrigin.UNENCRYPTED);
    gun.setTypes(List.of("WeaponGun.Gun"));
    GameItemLoadoutPort typeless = port(row.getId(), null, "cooling", null);
    typeless.setTypes(List.of());
    typeless.setGameItemId(cooler);
    List<GameItemLoadoutPort> stored = List.of(gun, typeless);
    when(ports.findAll()).thenReturn(stored);
    when(loadoutItems.factoryPartTypes(stored)).thenReturn(Map.of(cooler, "Cooler"));
    when(declaredPorts.findAll())
        .thenReturn(List.of(declaredPort(row.getId(), 0, 0, P4kValueOrigin.UNENCRYPTED)));

    CatalogueItemFacts facts = service.allItems().getFirst();

    assertThat(facts.defaultLoadout())
        .extracting(CatalogueLoadoutPortFacts::path, CatalogueLoadoutPortFacts::slotKind)
        .containsExactly(
            tuple("Hardpoint_Weapon", LoadoutSlotKind.WEAPON_GUN),
            tuple("cooling", LoadoutSlotKind.COOLER));
    assertThat(facts.ports())
        .extracting(CatalogueItemPortFacts::slotKind)
        .containsExactly(LoadoutSlotKind.WEAPON_GUN);
  }

  @Test
  void defaultMountsAreOrderedByVehicleGuidAndAnUnattestedOneIsEncrypted() {
    GameItem row = item();
    stub(row);
    UUID first = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    UUID second = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    when(mounts.findAllMounts())
        .thenReturn(
            List.of(
                mount(row.getId(), second, 1, 0, null),
                mount(row.getId(), first, 2, 1, P4kValueOrigin.UNENCRYPTED),
                mount(UUID.randomUUID(), first, 9, 9, P4kValueOrigin.UNENCRYPTED)));

    CatalogueItemFacts facts = service.allItems().getFirst();

    assertThat(facts.defaultMounts())
        .containsExactly(
            new CatalogueItemMountFacts(first, 2, 1, P4kValueOrigin.UNENCRYPTED),
            new CatalogueItemMountFacts(second, 1, 0, P4kValueOrigin.ENCRYPTED));
  }

  @Test
  void declaredPortsAreOrderedByContainerThenOrdinal_withoutDisplayNames_unattestedEncrypted() {
    GameItem row = item();
    stub(row);
    GameItemPort later = declaredPort(row.getId(), 1, 0, P4kValueOrigin.UNENCRYPTED);
    GameItemPort first = declaredPort(row.getId(), 0, 2, null);
    GameItemPort foreign = declaredPort(UUID.randomUUID(), 0, 0, P4kValueOrigin.UNENCRYPTED);
    when(declaredPorts.findAll()).thenReturn(List.of(later, foreign, first));

    CatalogueItemFacts facts = service.allItems().getFirst();

    assertThat(facts.ports())
        .containsExactly(
            new CatalogueItemPortFacts(
                0,
                2,
                "hardpoint_weapon",
                1,
                3,
                List.of("WeaponGun.Gun"),
                List.of("uneditable"),
                List.of("$tagA"),
                List.of("$compatible"),
                null,
                P4kValueOrigin.ENCRYPTED),
            new CatalogueItemPortFacts(
                1,
                0,
                "hardpoint_weapon",
                1,
                3,
                List.of("WeaponGun.Gun"),
                List.of("uneditable"),
                List.of("$tagA"),
                List.of("$compatible"),
                null,
                P4kValueOrigin.UNENCRYPTED));
  }

  @Test
  void tagsCarryTheirRowsOrigin_andAnItemWithoutTagsHasNone() {
    GameItem tagged = item();
    GameItem bare = item();
    stub(tagged, bare);
    when(tags.findAll())
        .thenReturn(
            List.of(
                new GameItemTags(
                    tagged.getId(),
                    List.of("$VNCL", "LaserCannon"),
                    List.of("flightReady"),
                    P4kValueOrigin.UNENCRYPTED)));

    List<CatalogueItemFacts> facts = service.allItems();

    assertThat(facts.getFirst().tags()).containsExactly("$VNCL", "LaserCannon");
    assertThat(facts.getFirst().requiredTags()).containsExactly("flightReady");
    assertThat(facts.getFirst().tagOrigin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(facts.get(1).tags()).isEmpty();
    assertThat(facts.get(1).requiredTags()).isEmpty();
    assertThat(facts.get(1).tagOrigin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
  }

  @Test
  void unattestedTags_areEncrypted() {
    GameItem row = item();
    stub(row);
    when(tags.findAll())
        .thenReturn(List.of(new GameItemTags(row.getId(), List.of("a"), List.of(), null)));

    assertThat(service.allItems().getFirst().tagOrigin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
  }

  @Test
  void eachTableIsReadOnceWhateverTheItemCount() {
    stub(item(), item(), item());

    assertThat(service.allItems()).hasSize(3);

    verify(items).findAllWithManufacturer();
    verify(items).findAllStats();
    verify(items).findAllFacts();
    verify(ports).findAll();
    verify(mounts).findAllMounts();
    verify(declaredPorts).findAll();
    verify(tags).findAll();
    verifyNoMoreInteractions(items, ports, mounts, declaredPorts, tags);
  }

  private static GameItemPort declaredPort(
      UUID item, int container, int ordinal, @Nullable P4kValueOrigin origin) {
    return new GameItemPort(
        item,
        container,
        ordinal,
        "hardpoint_weapon",
        "@item_port_weapon",
        "Weapon",
        "Waffe",
        1,
        3,
        List.of("WeaponGun.Gun"),
        List.of("uneditable"),
        List.of("$tagA"),
        List.of("$compatible"),
        origin);
  }

  private void stub(GameItem... rows) {
    when(items.findAllWithManufacturer()).thenReturn(List.of(rows));
  }

  private static GameItem item() {
    Manufacturer manufacturer = new Manufacturer();
    manufacturer.setId(UUID.randomUUID());
    manufacturer.setP4kUuid(UUID.randomUUID());
    GameItem row = new GameItem();
    row.setId(UUID.randomUUID());
    row.setP4kUuid(UUID.randomUUID());
    row.setClassName("COOL_AEGS_S01");
    row.setName("Bracer");
    row.setManufacturer(manufacturer);
    row.setWikiType("Cooler");
    row.setSizeClass(1);
    row.setGrade("C");
    row.setItemClass(ShipComponentClass.MILITARY);
    row.setMass(42.0);
    row.setKind(GameItemKind.VEHICLE_ITEM);
    row.setUnobtainableSince(UNOBTAINABLE);
    return row;
  }

  private static GameItemLoadoutPort port(
      UUID owner, @Nullable UUID parent, String name, @Nullable P4kValueOrigin origin) {
    GameItemLoadoutPort port = new GameItemLoadoutPort();
    port.setId(UUID.randomUUID());
    port.setOwnerItemId(owner);
    port.setParentId(parent);
    port.setName(name);
    port.setMinSize(1);
    port.setMaxSize(2);
    port.setTypes(List.of("Battery"));
    port.setFlags(List.of());
    port.setPortTags(List.of());
    port.setRequiredTags(List.of());
    port.setP4kValueOrigin(origin);
    return port;
  }

  private static GameItemDefaultMountRepository.StoredMount mount(
      UUID item, UUID vehicle, int editable, int fixed, @Nullable P4kValueOrigin origin) {
    return new GameItemDefaultMountRepository.StoredMount() {
      @Override
      public UUID getGameItemId() {
        return item;
      }

      @Override
      public UUID getVehicleGuid() {
        return vehicle;
      }

      @Override
      public int getEditableMounts() {
        return editable;
      }

      @Override
      public int getFixedMounts() {
        return fixed;
      }

      @Override
      public P4kValueOrigin getP4kValueOrigin() {
        return origin;
      }
    };
  }
}
