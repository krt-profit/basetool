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

package de.greluc.krt.profit.basetool.backend.starmap.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapShopFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapShopStock;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTerminalFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTerminalKind;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Which shops a place has (REQ-MAP-018). */
class StarmapShopTest {

  private static final MapTerminalFacts ARMS = terminal("Arms desk", MapTerminalKind.ITEM);
  private static final MapTerminalFacts CARGO = terminal("Cargo desk", MapTerminalKind.COMMODITY);
  private static final MapTerminalFacts SHIPS =
      terminal("Astro Armada", MapTerminalKind.VEHICLE_DEALER);
  private static final MapTerminalFacts ORE = terminal("Ore desk", MapTerminalKind.REFINERY);

  @Test
  @DisplayName("the game's shops join the terminal they are linked to")
  void linkedShopsJoinTheirTerminal() {
    MapShopFacts front = shop("front", null, ARMS.id());
    MapShopFacts back = shop("back", "PERSONAL_WEAPON", ARMS.id());

    assertThat(shops(List.of(ARMS), List.of(front, back)))
        .containsExactly(
            new StarmapShop(
                ARMS.id(),
                "Arms desk",
                "PERSONAL_WEAPON",
                MapTerminalKind.ITEM,
                List.of(front.id(), back.id())));
  }

  @Test
  @DisplayName("a shop without a shown terminal stands alone, one at a cargo desk is trade")
  void aShopWithoutATerminalStandsAlone() {
    MapShopFacts bar = shop("bar", "BAR", null);
    MapShopFacts behindAHiddenDesk = shop("stall", "FOOD", UUID.randomUUID());
    MapShopFacts refinery = shop("smelter", "REFINERY", ORE.id());
    MapShopFacts exchange = shop("exchange", "COMMEX", CARGO.id());

    List<StarmapShop> shops =
        shops(List.of(CARGO, ORE), List.of(bar, behindAHiddenDesk, refinery, exchange));

    assertThat(shops).extracting(StarmapShop::name).containsExactly("bar", "smelter", "stall");
    assertThat(shops).extracting(StarmapShop::terminalKind).containsOnlyNulls();
    assertThat(shops.getFirst().stock())
        .isEqualTo(new MapShopStock(bar.id(), null, List.of(bar.id())));
  }

  @Test
  @DisplayName("a vehicle dealer shows by name only")
  void aVehicleDealerShowsByNameOnly() {
    List<StarmapShop> shops = shops(List.of(SHIPS, ARMS), List.of());

    assertThat(shops).extracting(StarmapShop::name).containsExactly("Arms desk", "Astro Armada");
    assertThat(shops.getLast().stock()).isNull();
    assertThat(shops.getFirst().stock())
        .isEqualTo(new MapShopStock(ARMS.id(), ARMS.id(), List.of()));
  }

  @Test
  @DisplayName("shops with one name keep their order, whatever order they are read in")
  void sameNamesKeepTheirOrder() {
    List<MapShopFacts> twins =
        IntStream.range(0, 5)
            .mapToObj(i -> new MapShopFacts(idOf("twin" + i), "Twin", "Twin_" + i, null, null))
            .toList();

    assertThat(shops(List.of(), twins.reversed())).isEqualTo(shops(List.of(), twins));
  }

  private static List<StarmapShop> shops(
      List<MapTerminalFacts> terminals, List<MapShopFacts> shops) {
    return StarmapShop.at(
        MapObjectFixture.object("Manmade", "Everus")
            .withTerminals(terminals)
            .withShops(shops)
            .facts());
  }

  private static MapTerminalFacts terminal(String name, MapTerminalKind kind) {
    return new MapTerminalFacts(idOf(name), name, null, kind);
  }

  private static MapShopFacts shop(String name, String kind, UUID terminalId) {
    return new MapShopFacts(idOf(name), name, name, kind, terminalId);
  }

  private static UUID idOf(String name) {
    return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
  }
}
