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
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapPlaceReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapShopItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapShopReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapShopStock;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTerminalFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTerminalKind;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

/** The shops of a place and their items (REQ-MAP-018). */
class StarmapShopServiceTest {

  private static final Instant NOW = Instant.parse("2953-06-20T12:00:00Z");
  private static final Pageable PAGE = PageRequest.of(0, 50);
  private static final MapTerminalFacts ARMS = terminal("Arms desk", MapTerminalKind.ITEM);
  private static final MapTerminalFacts EMPTY = terminal("Empty desk", MapTerminalKind.ITEM);
  private static final MapTerminalFacts FUEL = terminal("Pumps", MapTerminalKind.FUEL);

  private final MapPlaceReader places = mock(MapPlaceReader.class);
  private final MapShopReader reader = mock(MapShopReader.class);
  private final StarmapShopService shops =
      new StarmapShopService(
          new StarmapPlaces(places),
          reader,
          new StarmapProperties(
              new StarmapProperties.Grouping(100_000),
              new StarmapProperties.Measure(10, 60),
              new StarmapProperties.Shops(30)),
          Clock.fixed(NOW, ZoneOffset.UTC));

  private MapObjectFacts place;

  @BeforeEach
  void setUp() {
    place =
        MapObjectFixture.object("Manmade", "Everus")
            .linked()
            .withTerminals(List.of(ARMS, EMPTY, FUEL))
            .facts();
    when(places.facts(place.id())).thenReturn(Optional.of(place));
  }

  @Test
  @DisplayName("a shop with an item list counts its items, any other shows by name")
  void aShopCountsItsItems() {
    when(reader.itemCounts(any())).thenReturn(Map.of(ARMS.id(), 12));

    assertThat(shops.read(place.id()).orElseThrow().shops())
        .extracting(StarmapShopDto::name, StarmapShopDto::itemCount)
        .containsExactly(tuple("Arms desk", 12), tuple("Empty desk", 0), tuple("Pumps", null));
  }

  @Test
  @DisplayName("a price older than the limit is old, an unknown price never")
  void anAgedPriceIsOld() {
    Instant atTheLimit = NOW.minus(Duration.ofDays(30));
    when(reader.items(new MapShopStock(ARMS.id(), ARMS.id(), List.of()), "gun", PAGE))
        .thenReturn(
            new PageImpl<>(
                List.of(
                    item(5.0, null, atTheLimit),
                    item(null, 5.0, atTheLimit.minusSeconds(1)),
                    item(5.0, null, null),
                    item(null, null, null))));

    assertThat(shops.items(place.id(), ARMS.id(), "gun", PAGE).orElseThrow())
        .extracting(StarmapShopItemDto::old)
        .containsExactly(false, true, true, false);
  }

  @Test
  @DisplayName("only a shop of the place with an item list opens")
  void onlyAShopOfThePlaceOpens() {
    assertThat(shops.items(place.id(), FUEL.id(), null, PAGE)).isEmpty();
    assertThat(shops.items(place.id(), UUID.randomUUID(), null, PAGE)).isEmpty();
    assertThat(shops.items(UUID.randomUUID(), ARMS.id(), null, PAGE)).isEmpty();
  }

  private static MapShopItem item(
      @Nullable Double buyPrice, @Nullable Double sellPrice, @Nullable Instant reportedAt) {
    return new MapShopItem(UUID.randomUUID(), "Gun", null, buyPrice, sellPrice, reportedAt);
  }

  private static MapTerminalFacts terminal(String name, MapTerminalKind kind) {
    return new MapTerminalFacts(UUID.randomUUID(), name, null, kind);
  }
}
