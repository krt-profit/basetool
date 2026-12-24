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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapShopItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapShopReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapShopStock;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Terminal;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

/** The items of the starmap's shops (REQ-MAP-018). */
@SpringBootTest
@Transactional
class StoredMapShopsIntegrationTest {

  /** The number of items of the largest shops. */
  private static final int MANY = 1_000;

  private static final int PAGE_SIZE = 50;

  @Autowired private MapShopReader shops;
  @Autowired private EntityManager entities;

  private StoredMapRows rows;
  private Terminal desk;
  private Shop shop;

  @BeforeEach
  void setUp() {
    rows = new StoredMapRows(entities);
    desk = rows.terminal(row -> row.setType("item"), "Arms desk");
    shop = rows.shop("arms", _ -> {});
  }

  @Test
  @DisplayName("priced items come first, then those only the game's list names")
  void pricedItemsComeFirst() {
    price(item("Map Rifle"), 1_200.0, 0.0);
    price(item("map pistol"), 0.0, 40.0);
    price(item("Map Cleared"), 0.0, null);
    list(item("Map Ammo"));
    GameItem both = item("Map Zero");
    price(both, 10.0, null);
    list(both);

    Page<MapShopItem> page = read(null, 0);

    assertThat(page)
        .extracting(MapShopItem::name, MapShopItem::buyPrice, MapShopItem::sellPrice)
        .containsExactly(
            tuple("map pistol", null, 40.0),
            tuple("Map Rifle", 1_200.0, null),
            tuple("Map Zero", 10.0, null),
            tuple("Map Ammo", null, null));
    assertThat(page.getContent().getFirst().reportedAt()).isEqualTo(Instant.ofEpochSecond(1_000));
    assertThat(counts()).containsExactly(Map.entry(desk.getId(), 4));
  }

  @Test
  @DisplayName("a shop without a terminal lists its known items without prices")
  void aShopWithoutATerminalHasNoPrices() {
    GameItem rifle = item("Map Rifle");
    price(rifle, 1_200.0, null);
    list(rifle);
    GameItem gone = item("Map Gone");
    gone.setP4kDeletedAt(Instant.now());
    list(gone);
    entities.flush();
    MapShopStock alone = new MapShopStock(shop.getId(), null, List.of(shop.getId()));

    assertThat(shops.items(alone, null, PageRequest.of(0, PAGE_SIZE)))
        .extracting(MapShopItem::name, MapShopItem::buyPrice)
        .containsExactly(tuple("Map Rifle", null));
    assertThat(shops.itemCounts(List.of(alone))).containsExactly(Map.entry(shop.getId(), 1));
    assertThat(shops.itemCounts(List.of())).isEmpty();
  }

  @Test
  @DisplayName("a shop of a thousand items opens page by page, and its search reaches all of them")
  void aLargeShopOpensPageByPage() {
    for (int i = 0; i < MANY; i++) {
      price(item("Map item %04d".formatted(i)), 10.0, null);
    }
    GameItem german = item("Map last");
    german.setNameDe("Karte 100%");
    price(german, 10.0, null);

    List<String> names = new ArrayList<>();
    Page<MapShopItem> page = read(null, 0);
    while (page.hasNext()) {
      page.forEach(item -> names.add(item.name()));
      page = read(null, page.getNumber() + 1);
    }
    page.forEach(item -> names.add(item.name()));

    assertThat(page.getTotalElements()).isEqualTo(MANY + 1);
    assertThat(names).hasSize(MANY + 1).doesNotHaveDuplicates().isSorted();
    assertThat(read("ITEM 0999", 0)).extracting(MapShopItem::name).containsExactly("Map item 0999");
    assertThat(read("100%", 0)).extracting(MapShopItem::name).containsExactly("Map last");
  }

  private MapShopStock stock() {
    return new MapShopStock(desk.getId(), desk.getId(), List.of(shop.getId()));
  }

  private Page<MapShopItem> read(@Nullable String search, int page) {
    entities.flush();
    return shops.items(stock(), search, PageRequest.of(page, PAGE_SIZE));
  }

  private Map<UUID, Integer> counts() {
    return shops.itemCounts(List.of(stock()));
  }

  private GameItem item(String name) {
    GameItem item = new GameItem();
    item.setName(name);
    entities.persist(item);
    return item;
  }

  private void price(GameItem item, @Nullable Double buyPrice, @Nullable Double sellPrice) {
    GameItemPrice price = new GameItemPrice();
    price.setGameItem(item);
    price.setTerminal(desk);
    price.setPriceBuy(buyPrice);
    price.setPriceSell(sellPrice);
    price.setDateModified(1_000L);
    entities.persist(price);
  }

  private void list(GameItem item) {
    entities.persist(new ShopItem(shop.getId(), item.getId(), null));
  }
}
