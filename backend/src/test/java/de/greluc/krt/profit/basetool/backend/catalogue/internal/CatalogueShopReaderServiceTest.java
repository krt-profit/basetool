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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueShopFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShopDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShopKind;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** The bulk read of every shop for the member variant of the catalogue exchange. */
@ExtendWith(MockitoExtension.class)
class CatalogueShopReaderServiceTest {

  private static final Instant HIDDEN = Instant.parse("2026-11-02T00:00:00Z");
  private static final UUID LOW_GUID = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
  private static final UUID HIGH_GUID = UUID.fromString("ffffffff-0000-0000-0000-0000000000a1");

  @Mock private CatalogueShopFactsRepository shops;

  @InjectMocks private CatalogueShopReaderService service;

  @Test
  void aShopCarriesItsValuesItsStarmapLinkAndItsItemsOrderedByGuid() {
    Shop shop = shop("100,200,300");
    UUID object = UUID.randomUUID();
    UUID objectGuid = UUID.randomUUID();
    shop.setStarmapObjectId(object);
    UUID high = UUID.randomUUID();
    UUID low = UUID.randomUUID();
    UUID unknown = UUID.randomUUID();
    when(shops.findAllShops()).thenReturn(List.of(shop));
    when(shops.findShopStarmapGuids()).thenReturn(List.of(new StoredGuid(object, objectGuid)));
    when(shops.findAllItems())
        .thenReturn(
            List.of(
                new StoredShopItem(shop.getId(), unknown, null),
                new StoredShopItem(shop.getId(), high, HIGH_GUID),
                new StoredShopItem(shop.getId(), low, LOW_GUID)));

    CatalogueShopFacts facts = service.allShops().getFirst();

    assertThat(facts.id()).isEqualTo(shop.getId());
    assertThat(facts.p4kUuid()).isEqualTo(P4kShopDto.guidOf("100,200,300"));
    assertThat(facts.key()).isEqualTo("100,200,300");
    assertThat(facts.entityGuid()).isEqualTo(shop.getEntityGuid());
    assertThat(facts.entityName()).isEqualTo("SCShop_CommEx_TDD_NewBabbage");
    assertThat(facts.registryName()).isEqualTo("TDD New Babbage");
    assertThat(facts.starSystem()).isEqualTo("stanton");
    assertThat(facts.locationName()).isEqualTo("NewBabbage");
    assertThat(facts.kind()).isEqualTo("COMMEX");
    assertThat(facts.brand()).isEqualTo("TDD");
    assertThat(facts.commodityExchange()).isTrue();
    assertThat(facts.inventory()).isEqualTo("tdd_newbabbage");
    assertThat(facts.starmapObjectId()).isEqualTo(object);
    assertThat(facts.starmapObjectP4kUuid()).isEqualTo(objectGuid);
    assertThat(facts.items())
        .containsExactly(
            new CatalogueShopFacts.Item(low, LOW_GUID),
            new CatalogueShopFacts.Item(high, HIGH_GUID),
            new CatalogueShopFacts.Item(unknown, null));
  }

  @Test
  void aShopWithoutAnInventoryHasNoItemListAndAHiddenOneKeepsItsStamp() {
    Shop shop = shop("400");
    shop.setInventory(null);
    shop.setKind(null);
    shop.setP4kHiddenAt(HIDDEN);
    when(shops.findAllShops()).thenReturn(List.of(shop));
    when(shops.findShopStarmapGuids()).thenReturn(List.of());
    when(shops.findAllItems()).thenReturn(List.of());

    CatalogueShopFacts facts = service.allShops().getFirst();

    assertThat(facts.items()).isNull();
    assertThat(facts.kind()).isNull();
    assertThat(facts.starmapObjectP4kUuid()).isNull();
    assertThat(facts.p4kHiddenAt()).isEqualTo(HIDDEN);
  }

  @Test
  void aShopWithAKnownButEmptyItemListHasAnEmptyList() {
    Shop shop = shop("500");
    when(shops.findAllShops()).thenReturn(List.of(shop));
    when(shops.findShopStarmapGuids()).thenReturn(List.of());
    when(shops.findAllItems()).thenReturn(List.of());

    assertThat(service.allShops().getFirst().items()).isEmpty();
  }

  private static Shop shop(String key) {
    Shop shop = new Shop();
    shop.setId(UUID.randomUUID());
    shop.setShopKey(key);
    shop.setP4kUuid(P4kShopDto.guidOf(key));
    shop.setEntityGuid(UUID.randomUUID());
    shop.setEntityName("SCShop_CommEx_TDD_NewBabbage");
    shop.setRegistryName("TDD New Babbage");
    shop.setStarSystem("stanton");
    shop.setLocationName("NewBabbage");
    shop.setKind(P4kShopKind.COMMEX);
    shop.setBrand("TDD");
    shop.setCommodityExchange(true);
    shop.setInventory("tdd_newbabbage");
    return shop;
  }
}
