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
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapGoodOffers;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapOffer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapOfferReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTerminalKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTradeSide;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialPrice;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Terminal;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Consumer;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** Who trades a commodity or sells an item (REQ-MAP-024). */
@SpringBootTest
@Transactional
class StoredMapOffersIntegrationTest {

  private static final Instant REPORTED = Instant.ofEpochSecond(1_000);

  @Autowired private MapOfferReader offers;
  @Autowired private EntityManager entities;

  private StoredMapRows rows;
  private StarmapObject place;

  @BeforeEach
  void setUp() {
    rows = new StoredMapRows(entities);
    rows.system();
    place = rows.stored(_ -> {});
  }

  @Test
  @DisplayName("a commodity is found at the terminals that trade it in the asked direction")
  void aCommodityIsFoundByDirection() {
    Material tin = material("Map Tin");
    price(terminal(place, _ -> {}), tin, "12.50", "0");
    price(terminal(place, _ -> {}), tin, null, "9");
    price(terminal(place, _ -> {}), material("Map Gold"), "1", "1");

    assertThat(commodity(tin, MapTradeSide.BUY).name()).isEqualTo("Map Tin");
    assertThat(commodity(tin, MapTradeSide.BUY).offers())
        .extracting(MapOffer::placeId, offer -> offer.price().doubleValue(), MapOffer::reportedAt)
        .containsExactly(tuple(place.getId(), 12.5, REPORTED));
    assertThat(commodity(tin, MapTradeSide.SELL).offers())
        .extracting(offer -> offer.price().doubleValue())
        .containsExactly(9.0);
  }

  @Test
  @DisplayName("a commodity counts with the average, and without one with the last reported price")
  void aCommodityCountsWithItsAverage() {
    Material tin = material("Map Tin");
    MaterialPrice averaged = price(terminal(place, _ -> {}), tin, "100", "1200");
    averaged.setPriceBuyAvg(new BigDecimal("130"));
    averaged.setPriceSellAvg(new BigDecimal("1000"));
    MaterialPrice untraded = price(terminal(place, _ -> {}), tin, null, "1100");
    untraded.setPriceBuyAvg(new BigDecimal("90"));
    untraded.setPriceSellAvg(BigDecimal.ZERO);

    assertThat(commodity(tin, MapTradeSide.BUY).offers())
        .extracting(offer -> offer.price().doubleValue(), offer -> offer.lastPrice().doubleValue())
        .containsExactly(tuple(130.0, 100.0));
    assertThat(commodity(tin, MapTradeSide.SELL).offers())
        .extracting(offer -> offer.price().doubleValue(), offer -> offer.lastPrice().doubleValue())
        .containsExactlyInAnyOrder(tuple(1000.0, 1200.0), tuple(1100.0, 1100.0));
  }

  @Test
  @DisplayName(
      "a hidden terminal, one of another kind and a place that left the game trade nothing")
  void whatTheMapDoesNotShowTradesNothing() {
    Material tin = material("Map Tin");
    price(terminal(place, row -> row.setHidden(true)), tin, "1", "1");
    price(terminal(place, row -> row.setIsAvailableLive(false)), tin, "1", "1");
    price(terminal(place, row -> row.setType("refinery")), tin, "1", "1");
    StarmapObject gone =
        rows.stored(row -> {
          row.setClassName("MapGone");
          row.setP4kDeletedAt(Instant.now());
        });
    price(terminal(gone, _ -> {}), tin, "1", "1");

    assertThat(commodity(tin, MapTradeSide.BUY).offers()).isEmpty();
  }

  @Test
  @DisplayName("an item is found at its priced terminals and at the shops whose list names it")
  void anItemIsFoundAtTerminalsAndShops() {
    final GameItem rifle = item("Map Rifle");
    final StarmapObject elsewhere = rows.stored(row -> row.setClassName("MapElsewhere"));
    price(terminal(place, row -> row.setType("item")), rifle, 1_200.0);
    price(terminal(place, row -> row.setType("item")), rifle, 0.0);
    final Terminal fuel = terminal(place, row -> row.setType("fuel"));
    entities.flush();
    list(shop("alone", row -> row.setStarmapObjectId(elsewhere.getId())), rifle);
    Shop pumps = shop("pumps", _ -> {});
    rows.update("UPDATE shop SET terminal_id = ?1 WHERE id = ?2", fuel.getId(), pumps.getId());
    list(pumps, rifle);
    list(shop("gone", row -> row.setP4kDeletedAt(Instant.now())), rifle);
    list(shop("other", row -> row.setStarmapObjectId(place.getId())), item("Map Ammo"));
    entities.flush();

    assertThat(offers.item(rifle.getId()).orElseThrow().offers())
        .extracting(MapOffer::placeId, MapOffer::terminalKind, MapOffer::price, MapOffer::lastPrice)
        .containsExactlyInAnyOrder(
            tuple(
                place.getId(),
                MapTerminalKind.ITEM,
                new BigDecimal("1200.0"),
                new BigDecimal("1200.0")),
            tuple(place.getId(), MapTerminalKind.FUEL, null, null),
            tuple(elsewhere.getId(), null, null, null));
  }

  @Test
  @DisplayName("a good the last import does not have is unknown, one nobody trades has no offer")
  void anUnknownGoodHasNoAnswer() {
    Material gone = material("Map Gone");
    gone.setP4kDeletedAt(Instant.now());
    entities.flush();

    assertThat(offers.commodity(gone.getId(), MapTradeSide.BUY)).isEmpty();
    assertThat(offers.item(UUID.randomUUID())).isEmpty();
    assertThat(commodity(material("Map Tin"), MapTradeSide.BUY).offers()).isEmpty();
    assertThat(offers.item(item("Map Rifle").getId()).orElseThrow().offers()).isEmpty();
  }

  private MapGoodOffers commodity(Material material, MapTradeSide side) {
    entities.flush();
    return offers.commodity(material.getId(), side).orElseThrow();
  }

  private Terminal terminal(StarmapObject at, Consumer<Terminal> changes) {
    Terminal terminal = rows.terminal(changes, "Desk");
    rows.link("terminal", terminal.getId(), at);
    return terminal;
  }

  private Shop shop(String key, Consumer<Shop> changes) {
    Shop shop = rows.shop(key, changes);
    entities.flush();
    return shop;
  }

  private void list(Shop shop, GameItem item) {
    entities.flush();
    ShopItem listed = new ShopItem();
    listed.setShopId(shop.getId());
    listed.setGameItemId(item.getId());
    entities.persist(listed);
  }

  private Material material(String name) {
    Material material = new Material();
    material.setName(name);
    material.setType(MaterialType.REFINED);
    entities.persist(material);
    return material;
  }

  private GameItem item(String name) {
    GameItem item = new GameItem();
    item.setName(name);
    entities.persist(item);
    return item;
  }

  private MaterialPrice price(
      Terminal terminal, Material material, @Nullable String buy, @Nullable String sell) {
    MaterialPrice price = new MaterialPrice();
    price.setTerminal(terminal);
    price.setMaterial(material);
    price.setPriceBuy(buy == null ? null : new BigDecimal(buy));
    price.setPriceSell(sell == null ? null : new BigDecimal(sell));
    price.setDateModified(REPORTED);
    entities.persist(price);
    return price;
  }

  private void price(Terminal terminal, GameItem item, double buy) {
    GameItemPrice price = new GameItemPrice();
    price.setTerminal(terminal);
    price.setGameItem(item);
    price.setPriceBuy(buy);
    price.setDateModified(REPORTED.getEpochSecond());
    entities.persist(price);
  }
}
