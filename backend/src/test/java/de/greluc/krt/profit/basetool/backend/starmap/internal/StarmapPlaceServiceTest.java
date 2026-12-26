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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapEquipment;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapEquipmentFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapFactOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectVisibility;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapPlaceDetails;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapPlaceReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapRefineryYield;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** What a member reads about a place (REQ-MAP-015). */
class StarmapPlaceServiceTest {

  private final MapPlaceReader reader = mock(MapPlaceReader.class);
  private final StarmapPlaceService places = new StarmapPlaceService(reader);

  @Test
  @DisplayName("a shown place carries everything the catalogue knows")
  void aShownPlaceCarriesEverything() {
    StarmapPlaceDto place = read(station().facts()).orElseThrow();

    assertThat(place.name()).isEqualTo("Everus");
    assertThat(place.inGame()).isTrue();
    assertThat(place.armistice()).isTrue();
    assertThat(place.monitored()).isFalse();
    assertThat(place.faction()).isEqualTo("UEE");
    assertThat(place.jurisdiction()).isEqualTo("Hurston");
    assertThat(place.jurisdictionDe()).isEqualTo("Hurston (DE)");
    assertThat(place.descriptionDe()).isEqualTo("Eine Station");
    assertThat(place.equipment()).hasSize(1);
    assertThat(place.furtherAmenities()).containsExactly("Zoo");
    assertThat(place.refineryYields()).hasSize(1);
  }

  @Test
  @DisplayName("an object no longer in the game opens with its name and nothing else")
  void anObjectNoLongerInTheGameShowsItsName() {
    MapObjectFixture retired = station().withVisibility(MapObjectVisibility.RETIRED);
    StarmapPlaceDto nameOnly =
        new StarmapPlaceDto(
            retired.facts().id(),
            "Everus",
            null,
            false,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            List.of(),
            List.of(),
            List.of());

    assertThat(read(retired.facts())).contains(nameOnly);
    assertThat(read(retired.withSystemId(null).facts())).contains(nameOnly);
    assertThat(read(retired.withStoragePlace("Lager").facts())).contains(nameOnly);
  }

  @Test
  @DisplayName("an object the starmap neither shows nor lists is not found")
  void anObjectThatAppearsNowhereIsNotFound() {
    assertThat(read(station().withVisibility(MapObjectVisibility.HIDDEN_BY_RULE).facts()))
        .isEmpty();
    assertThat(read(station().withVisibility(MapObjectVisibility.HIDDEN_BY_ADMIN).facts()))
        .isEmpty();
    assertThat(read(station().withSystemId(null).facts())).isEmpty();
    assertThat(places.read(UUID.randomUUID())).isEmpty();
  }

  private static MapObjectFixture station() {
    return MapObjectFixture.object("Manmade", "Everus")
        .withEquipment(List.of(new MapEquipmentFact(MapEquipment.CLINIC, MapFactOrigin.UEX)));
  }

  private Optional<StarmapPlaceDto> read(MapObjectFacts facts) {
    when(reader.details(facts.id()))
        .thenReturn(
            Optional.of(
                new MapPlaceDetails(
                    facts,
                    true,
                    false,
                    "UEE",
                    "Hurston",
                    "Hurston (DE)",
                    "A station",
                    "Eine Station",
                    List.of("Zoo"),
                    List.of(new MapRefineryYield(UUID.randomUUID(), "Gold", null, 4, 3, null)))));
    return places.read(facts.id());
  }
}
