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
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectVisibility;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapPlaceReader;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockBlock;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockCount;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockPage;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockRow;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockSection;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockSource;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;

/** How the map combines the stock sources (REQ-MAP-020). */
class StarmapStockServiceTest {

  private static final MapStockRow ROW = MapStockRow.builder().name("Gold").build();

  private final MapPlaceReader places = mock(MapPlaceReader.class);

  @Test
  @DisplayName(
      "sections stand in their order, empty ones are left out and shared entries count once")
  void sectionsAreCombined() {
    StarmapStockService stock =
        service(
            source(MapStockSection.UNIT_LAGER, new MapStockPage(List.of(ROW), 1, 5, 2, true)),
            source(MapStockSection.OWN_SHIPS, MapStockPage.EMPTY),
            source(MapStockSection.OWN_LAGER, MapStockPage.own(List.of(ROW), 3)));

    StarmapStockDto there = stock.read(place(MapObjectVisibility.VISIBLE)).orElseThrow();

    assertThat(there.sections())
        .extracting(StarmapStockSectionDto::section)
        .containsExactly(MapStockSection.OWN_LAGER, MapStockSection.UNIT_LAGER);
    assertThat(there.entries()).isEqualTo(6);
    assertThat(there.sections().getLast().allUnits()).isTrue();
  }

  @Test
  @DisplayName("a place that left the game keeps its stock, an unknown object has none")
  void aRetiredPlaceKeepsItsStock() {
    StarmapStockService stock =
        service(source(MapStockSection.OWN_LAGER, MapStockPage.own(List.of(ROW), 1)));

    UUID retired = place(MapObjectVisibility.RETIRED);
    assertThat(stock.read(retired)).isPresent();
    assertThat(stock.page(retired, MapStockSection.OWN_LAGER, 0)).isPresent();
    assertThat(stock.page(retired, MapStockSection.OWN_SHIPS, 0)).isEmpty();
    assertThat(stock.read(UUID.randomUUID())).isEmpty();
  }

  @Test
  @DisplayName("only the asked block is read, and a source without a place is left out")
  void onlyTheAskedBlockIsRead() {
    MapStockSource unit = mock(MapStockSource.class);
    when(unit.section()).thenReturn(MapStockSection.UNIT_LAGER);
    MapStockCount there = new MapStockCount(UUID.randomUUID(), 3);
    MapStockSource own = mock(MapStockSource.class);
    when(own.section()).thenReturn(MapStockSection.OWN_LAGER);
    when(own.places()).thenReturn(List.of(there));
    MapStockSource ships = mock(MapStockSource.class);
    when(ships.section()).thenReturn(MapStockSection.OWN_SHIPS);
    when(ships.places()).thenReturn(List.of());

    assertThat(service(unit, own, ships).places(MapStockBlock.OWN).sections())
        .containsExactly(
            new StarmapStockPlacesSectionDto(MapStockSection.OWN_LAGER, List.of(there)));
    verify(unit, never()).places();
  }

  @Test
  @DisplayName("two sources for one section stop the start")
  void twoSourcesForOneSectionAreRefused() {
    MapStockSource source = source(MapStockSection.OWN_LAGER, MapStockPage.EMPTY);

    assertThatIllegalStateException().isThrownBy(() -> service(source, source));
  }

  private UUID place(MapObjectVisibility visibility) {
    MapObjectFacts facts =
        MapObjectFixture.object("Manmade", "Everus")
            .withStoragePlace("Everus Harbor")
            .withVisibility(visibility)
            .facts();
    when(places.facts(facts.id())).thenReturn(Optional.of(facts));
    return facts.id();
  }

  private StarmapStockService service(MapStockSource... sources) {
    return new StarmapStockService(new StarmapPlaces(places), List.of(sources));
  }

  private static MapStockSource source(MapStockSection section, MapStockPage answer) {
    return new MapStockSource() {
      @Override
      public @NotNull MapStockSection section() {
        return section;
      }

      @Override
      public @NotNull MapStockPage read(@NotNull UUID placeId, @NotNull Pageable page) {
        return answer;
      }

      @Override
      public @NotNull List<MapStockCount> places() {
        return List.of();
      }
    };
  }
}
