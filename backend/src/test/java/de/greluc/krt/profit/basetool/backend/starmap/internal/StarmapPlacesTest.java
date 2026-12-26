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

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectVisibility;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapPlaceReader;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Which places a member may open on the starmap (REQ-MAP-009, REQ-MAP-015). */
class StarmapPlacesTest {

  private final MapPlaceReader reader = mock(MapPlaceReader.class);
  private final StarmapPlaces places = new StarmapPlaces(reader);

  @Test
  @DisplayName("a place the starmap shows opens")
  void aShownPlaceOpens() {
    MapObjectFacts station = MapObjectFixture.object("Manmade", "Everus").linked().facts();

    assertThat(find(station)).contains(station);
  }

  @Test
  @DisplayName("a place that appears nowhere, lies in no system or left the game does not")
  void anyOtherPlaceStaysShut() {
    MapObjectFixture station = MapObjectFixture.object("Manmade", "Everus").linked();

    assertThat(find(station.withVisibility(MapObjectVisibility.HIDDEN_BY_RULE).facts())).isEmpty();
    assertThat(find(station.withVisibility(MapObjectVisibility.HIDDEN_BY_ADMIN).facts())).isEmpty();
    assertThat(find(station.withSystemId(null).facts())).isEmpty();
    assertThat(
            find(
                station
                    .withStoragePlace("Lager")
                    .withVisibility(MapObjectVisibility.RETIRED)
                    .facts()))
        .isEmpty();
    assertThat(places.inGame(UUID.randomUUID())).isEmpty();
  }

  private Optional<MapObjectFacts> find(MapObjectFacts facts) {
    when(reader.facts(facts.id())).thenReturn(Optional.of(facts));
    return places.inGame(facts.id());
  }
}
