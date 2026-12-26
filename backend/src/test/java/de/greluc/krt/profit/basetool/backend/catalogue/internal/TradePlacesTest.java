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

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePlaceKind;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.data.projection.SpelAwareProxyProjectionFactory;

/** The place and location kind of a commodity terminal, every branch of it (REQ-TRADE-023). */
class TradePlacesTest {

  private static final String SYSTEM = "Test System";
  private static final UUID PLANET = UUID.randomUUID();
  private static final UUID SITE = UUID.randomUUID();
  private static final UUID ROOM = UUID.randomUUID();

  private final SpelAwareProxyProjectionFactory projections = new SpelAwareProxyProjectionFactory();

  @ParameterizedTest
  @CsvSource({"SPACE_STATION", "CITY", "OUTPOST"})
  @DisplayName("a terminal linked to a station, city or outpost takes its kind and attributes")
  void aLinkedPlaceGivesItsKind(TradePlaceKind kind) {
    TradePlaces places = places(Map.of(), linked(StarmapPlaceKind.valueOf(kind.name()), SITE));

    TradePlaces.Place place = places.placeOf(terminal(Map.of()), SITE);

    assertThat(place.kind()).isEqualTo(kind);
    assertThat(place.armistice()).isTrue();
    assertThat(place.monitored()).isFalse();
    assertThat(place.refuelling()).isTrue();
  }

  @Test
  @DisplayName("a terminal linked below a station takes the station's kind")
  void aPlaceAboveTheLinkCounts() {
    TradePlaces places =
        places(
            Map.of(ROOM, SITE, SITE, PLANET),
            linked(StarmapPlaceKind.POI, ROOM),
            linked(StarmapPlaceKind.SPACE_STATION, SITE));

    assertThat(places.placeOf(terminal(Map.of()), ROOM).kind())
        .isEqualTo(TradePlaceKind.SPACE_STATION);
  }

  @Test
  @DisplayName("a terminal directly under a planet is at another place without attributes")
  void aPlanetIsAnotherPlace() {
    TradePlaces.Place place = places(Map.of()).placeOf(terminal(Map.of()), PLANET);

    assertThat(place.kind()).isEqualTo(TradePlaceKind.OTHER);
    assertThat(place.armistice()).isNull();
    assertThat(place.monitored()).isNull();
    assertThat(place.refuelling()).isFalse();
  }

  @Test
  @DisplayName("a terminal at a point of interest is at another place with the point's attributes")
  void aPointOfInterestIsAnotherPlaceWithItsAttributes() {
    TradePlaces.Place place =
        places(Map.of(SITE, PLANET), linked(StarmapPlaceKind.POI, SITE))
            .placeOf(terminal(Map.of()), SITE);

    assertThat(place.kind()).isEqualTo(TradePlaceKind.OTHER);
    assertThat(place.armistice()).isTrue();
  }

  @ParameterizedTest
  @CsvSource(
      textBlock =
          """
          Port,  Town,  Camp,  SPACE_STATION
              ,  Town,  Camp,  CITY
              ,      ,  Camp,  OUTPOST
              ,      ,      ,  OTHER
          """)
  @DisplayName("without any link the UEX station, city and outpost names decide in order")
  void theUexNamesDecideInOrder(
      @Nullable String station,
      @Nullable String city,
      @Nullable String outpost,
      TradePlaceKind expected) {
    Map<String, Object> names = new HashMap<>();
    names.put("spaceStationName", station);
    names.put("cityName", city);
    names.put("outpostName", outpost);

    assertThat(places(Map.of()).placeOf(terminal(names), null).kind()).isEqualTo(expected);
  }

  @Test
  @DisplayName("a terminal linked to a body only is at another place, though UEX names an outpost")
  void aLinkToABodyBeatsAName() {
    TradePlaces places = places(Map.of(), named(StarmapPlaceKind.OUTPOST, "Camp"));

    TradePlaces.Place place = places.placeOf(terminal(Map.of("outpostName", "Camp")), PLANET);

    assertThat(place.kind()).isEqualTo(TradePlaceKind.OTHER);
    assertThat(place.armistice()).isNull();
    assertThat(place.monitored()).isNull();
    assertThat(place.refuelling()).isFalse();
  }

  @Test
  @DisplayName("a named place gives its own attributes when nothing is linked")
  void aNamedPlaceGivesItsAttributes() {
    TradePlaces places = places(Map.of(), named(StarmapPlaceKind.OUTPOST, "Camp"));

    TradePlaces.Place place = places.placeOf(terminal(Map.of("outpostName", "camp")), null);

    assertThat(place.kind()).isEqualTo(TradePlaceKind.OUTPOST);
    assertThat(place.armistice()).isTrue();
    assertThat(place.monitored()).isFalse();
    assertThat(place.refuelling()).isTrue();
  }

  @Test
  @DisplayName("a name two places of one system carry gives the kind but no attributes")
  void anAmbiguousNameGivesNoAttributes() {
    TradePlaces places =
        places(
            Map.of(),
            named(StarmapPlaceKind.OUTPOST, "Camp"),
            named(StarmapPlaceKind.OUTPOST, "Camp"));

    TradePlaces.Place place = places.placeOf(terminal(Map.of("outpostName", "Camp")), null);

    assertThat(place.kind()).isEqualTo(TradePlaceKind.OUTPOST);
    assertThat(place.armistice()).isNull();
  }

  @Test
  @DisplayName("a starmap tree with a loop still gives an answer")
  void aLoopInTheTreeEnds() {
    TradePlaces places = places(Map.of(SITE, ROOM, ROOM, SITE));

    assertThat(places.placeOf(terminal(Map.of()), SITE).kind()).isEqualTo(TradePlaceKind.OTHER);
  }

  private static TradePlaces places(Map<UUID, UUID> parents, TradePlaceRow... rows) {
    return new TradePlaces(List.of(rows), parents);
  }

  private TradeTerminalRow terminal(Map<String, Object> names) {
    Map<String, Object> values = new HashMap<>(names);
    values.put("starSystemName", SYSTEM);
    return projections.createProjection(TradeTerminalRow.class, values);
  }

  private TradePlaceRow linked(StarmapPlaceKind kind, UUID object) {
    return place(kind, kind.name(), object);
  }

  private TradePlaceRow named(StarmapPlaceKind kind, String name) {
    return place(kind, name, null);
  }

  private TradePlaceRow place(StarmapPlaceKind kind, String name, @Nullable UUID object) {
    Map<String, Object> values = new HashMap<>();
    values.put("kind", kind);
    values.put("name", name);
    values.put("starSystemName", SYSTEM);
    values.put("starmapObjectId", object);
    values.put("armistice", true);
    values.put("monitored", false);
    values.put("refuelling", true);
    return projections.createProjection(TradePlaceRow.class, values);
  }
}
