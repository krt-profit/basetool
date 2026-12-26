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

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapCommodityOffer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapPlaceReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTradeReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTradeTerminal;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialPrice;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Terminal;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceAge;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** What the commodity terminals of a place trade (REQ-MAP-017). */
@SpringBootTest
@Transactional
class StoredMapTradeIntegrationTest {

  @Autowired private MapPlaceReader places;
  @Autowired private MapTradeReader trade;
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
  @DisplayName("a terminal carries its loading modes, its largest box and its prices with ages")
  void aTerminalCarriesItsPrices() {
    Terminal desk =
        terminal(
            "B desk",
            row -> {
              row.setIsAutoLoad(true);
              row.setHasFreightElevator(true);
              row.setMaxContainerSize(32);
            });
    final Material tin = material("Map Tin");
    final Material gold = material("Map Gold");
    Instant recent = Instant.now().minus(Duration.ofDays(1));
    Instant old = Instant.now().minus(Duration.ofDays(20));
    price(
        desk,
        tin,
        row -> {
          row.setPriceBuy(new BigDecimal("12.50"));
          row.setScuBuy(40L);
          row.setPriceSell(BigDecimal.ZERO);
          row.setScuSell(7L);
          row.setDateModified(recent);
        });
    price(
        desk,
        gold,
        row -> {
          row.setPriceSell(new BigDecimal("90.00"));
          row.setScuSell(0L);
          row.setDateModified(old);
        });

    MapTradeTerminal terminal = read().getFirst();

    assertThat(terminal.autoLoad()).isTrue();
    assertThat(terminal.loadingDock()).isFalse();
    assertThat(terminal.freightElevator()).isTrue();
    assertThat(terminal.largestBox()).isEqualTo(32);
    assertThat(terminal.offers())
        .extracting(MapCommodityOffer::name)
        .containsExactly("Map Gold", "Map Tin");
    MapCommodityOffer sold = terminal.offers().getLast();
    assertThat(sold.materialId()).isEqualTo(tin.getId());
    assertThat(sold.buyPrice()).isEqualByComparingTo("12.5");
    assertThat(sold.stock()).isEqualTo(40);
    assertThat(sold.sellPrice()).isNull();
    assertThat(sold.demand()).isNull();
    assertThat(sold.age()).isEqualTo(TradePriceAge.FRESH);
    MapCommodityOffer bought = terminal.offers().getFirst();
    assertThat(bought.sellPrice()).isEqualByComparingTo("90");
    assertThat(bought.demand()).isZero();
    assertThat(bought.age()).isEqualTo(TradePriceAge.EXPIRED);
  }

  @Test
  @DisplayName("a stock of zero is a statement, a missing one is not")
  void anEmptyStockIsAStatement() {
    Terminal desk = terminal("Desk", _ -> {});
    price(
        desk,
        material("Map A"),
        row -> {
          row.setPriceBuy(BigDecimal.TEN);
          row.setScuBuy(0L);
        });
    price(desk, material("Map B"), row -> row.setPriceBuy(BigDecimal.TEN));

    assertThat(read().getFirst().offers())
        .extracting(MapCommodityOffer::stock)
        .containsExactly(0L, null);
  }

  @Test
  @DisplayName("a terminal without a price stays, a hidden one and one of another kind do not")
  void onlyShownCommodityTerminalsTrade() {
    terminal("A desk", _ -> {});
    price(
        terminal("B desk", row -> row.setHidden(true)),
        material("Map Tin"),
        row -> row.setPriceBuy(BigDecimal.TEN));
    terminal("C desk", row -> row.setType("item"));
    Terminal raw = terminal("D desk", row -> row.setType("commodity_raw"));
    price(raw, material("Map Ore"), row -> row.setPriceBuy(BigDecimal.ZERO));

    assertThat(read()).extracting(MapTradeTerminal::name).containsExactly("A desk", "D desk");
    assertThat(read()).allSatisfy(terminal -> assertThat(terminal.offers()).isEmpty());
  }

  private List<MapTradeTerminal> read() {
    entities.flush();
    return trade.tradeAt(places.facts(place.getId()).orElseThrow());
  }

  private Terminal terminal(String name, Consumer<Terminal> changes) {
    Terminal terminal = rows.terminal(changes, name);
    rows.link("terminal", terminal.getId(), place);
    return terminal;
  }

  private Material material(String name) {
    Material material = new Material();
    material.setName(name);
    material.setType(MaterialType.REFINED);
    entities.persist(material);
    return material;
  }

  private void price(Terminal terminal, Material material, Consumer<MaterialPrice> changes) {
    MaterialPrice price = new MaterialPrice();
    price.setTerminal(terminal);
    price.setMaterial(material);
    changes.accept(price);
    entities.persist(price);
  }
}
