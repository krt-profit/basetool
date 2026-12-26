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

import static de.greluc.krt.profit.basetool.backend.starmap.internal.MapObjectFixture.SYSTEM;
import static de.greluc.krt.profit.basetool.backend.starmap.internal.MapObjectFixture.object;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapCatalogueFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapEquipment;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapEquipmentFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapFactOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectVisibility;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapShopFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapSystemFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTerminalFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTerminalKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapUexName;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SurfaceType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SystemGraph;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** What one star system hands to the starmap (REQ-MAP-009, REQ-MAP-011, REQ-MAP-013). */
class StarmapServiceTest {

  private static final UUID OTHER = UUID.fromString("7e5b0000-0000-4000-8000-0000000000c2");

  private static final StarmapProperties PROPERTIES =
      new StarmapProperties(
          new StarmapProperties.Grouping(100_000),
          new StarmapProperties.Measure(4, 60),
          new StarmapProperties.Shops(30),
          new StarmapProperties.Filter(120));

  @Test
  @DisplayName("an object carries what the page searches, filters and draws")
  void anObjectCarriesItsFacts() {
    MapTerminalFacts terminal =
        new MapTerminalFacts(OTHER, "Admin", "ADM", MapTerminalKind.COMMODITY);
    MapTerminalFacts fuel = new MapTerminalFacts(SYSTEM, "Pumps", null, MapTerminalKind.FUEL);
    MapShopFacts shop = new MapShopFacts(OTHER, "Platinum Bay", "PlatinumBay", "SERVICE", null);
    MapObjectFacts planet = object("Planet", "Hurston").at(1_000).facts();
    MapObjectFacts zone =
        object("LandingZone", "Lorville")
            .at(2_000)
            .withNavIcon("LandingZone")
            .withNameDe("Lorville (DE)")
            .withStoragePlace("Lager Lorville")
            .withUexNames(List.of(new MapUexName("Lorville City", "LOR", "LV")))
            .withEquipment(List.of(new MapEquipmentFact(MapEquipment.REFINERY, MapFactOrigin.UEX)))
            .withTerminals(List.of(terminal, fuel))
            .withShops(List.of(shop))
            .facts();

    assertThat(read(planet, zone).objects())
        .contains(
            new StarmapObjectDto(
                zone.id(),
                "Lorville",
                "Lorville (DE)",
                "Lager Lorville",
                List.of(new MapUexName("Lorville City", "LOR", "LV")),
                MapObjectKind.LANDING_ZONE,
                null,
                new StarmapPositionDto(2_000_000, 0, 0),
                null,
                null,
                planet.id(),
                true,
                null,
                true,
                List.of(MapEquipment.REFINERY),
                List.of(terminal, fuel),
                List.of(shop),
                1,
                2));
  }

  @Test
  @DisplayName("a body carries its radius in whole metres and its surface type")
  void aBodyCarriesItsRadiusAndSurface() {
    MapObjectFixture hurston = object("Planet", "Hurston").withBodyRadius(1_000_000.6);

    StarmapSystemDto painted = read(hurston.withSurfaceType(SurfaceType.DESERT).facts());

    assertThat(painted.objects())
        .extracting(StarmapObjectDto::radius, StarmapObjectDto::surfaceType)
        .containsExactly(tuple(1_000_001L, SurfaceType.DESERT));
    assertThat(read(hurston.facts()).checksum())
        .as("a new surface type loads the system again")
        .isNotEqualTo(painted.checksum());
  }

  @Test
  @DisplayName("a system holds its own objects that are drawn or listed, and nothing else")
  void aSystemHoldsItsShownObjects() {
    StarmapSystemDto system =
        read(
            object("Outpost", "Shown").facts(),
            object("Outpost", "Gone").withVisibility(MapObjectVisibility.RETIRED).facts(),
            object("Outpost", "Elsewhere").withSystemId(OTHER).facts(),
            object("Outpost", "Nowhere").withSystemId(null).facts(),
            object("Outpost", "Listed").withPosition(null).linked().facts());

    assertThat(system.name()).isEqualTo("Stanton");
    assertThat(system.objects())
        .extracting(StarmapObjectDto::name, StarmapObjectDto::drawn, StarmapObjectDto::mark)
        .containsExactlyInAnyOrder(
            tuple("Shown", true, null), tuple("Listed", false, MapObjectMark.POSITION_UNKNOWN));
  }

  @Test
  @DisplayName("no place belongs to a body the map does not draw")
  void aHiddenBodyHoldsNoPlaces() {
    MapObjectFacts hidden =
        object("Planet", "Hidden").withVisibility(MapObjectVisibility.HIDDEN_BY_RULE).facts();

    assertThat(read(hidden, object("Outpost", "Place").facts()).objects())
        .singleElement()
        .extracting(StarmapObjectDto::bodyId)
        .isNull();
  }

  @Test
  @DisplayName("an object without a game name goes by its storage place, UEX or its record")
  void anObjectAlwaysHasAName() {
    MapObjectFixture unnamed = object("Outpost", "Record").withName(null);

    assertThat(nameOf(unnamed)).isEqualTo("Record_Record");
    assertThat(nameOf(unnamed.withUexNames(List.of(new MapUexName("UEX", null, null)))))
        .isEqualTo("UEX");
    assertThat(nameOf(unnamed.withStoragePlace("Lager").withName(" "))).isEqualTo("Lager");
    assertThat(nameOf(unnamed.withClassName(null))).isEqualTo(unnamed.facts().id().toString());
  }

  @Test
  @DisplayName("the checksum follows the objects and the name, and nothing else")
  void theChecksumFollowsTheContent() {
    MapObjectFacts place = object("Outpost", "Place").facts();
    MapObjectFacts moved = object("Outpost", "Place").at(1).facts();
    String checksum = read(place).checksum();

    assertThat(checksum).hasSize(64);
    assertThat(read(place, object("Outpost", "Away").withSystemId(OTHER).facts()).checksum())
        .isEqualTo(checksum);
    assertThat(read(moved).checksum()).isNotEqualTo(checksum);
    assertThat(only(starmap(new MapSystemFacts(SYSTEM, "Pyro", true), place)).checksum())
        .isNotEqualTo(checksum);
  }

  @Test
  @DisplayName("a system the game does not have yet shows once it holds an object")
  void aSystemOutsideTheGameNeedsAnObject() {
    MapSystemFacts terra = new MapSystemFacts(SYSTEM, "Terra", false);
    MapSystemFacts pyro = new MapSystemFacts(SYSTEM, "Pyro", true);

    assertThat(starmap(terra).systems()).isEmpty();
    assertThat(starmap(terra, object("Star", "Terra Star").facts()).systems()).hasSize(1);
    assertThat(only(starmap(pyro)).objects()).isEmpty();
  }

  @Test
  @DisplayName(
      "each system counts its objects by kind, all of them and those the starting state shows")
  void eachSystemCountsItsObjects() {
    assertThat(
            read(
                    object("Outpost", "One").facts(),
                    object("Planet", "Hurston").facts(),
                    object("Outpost", "Two").withPosition(null).linked().facts(),
                    object("AsteroidBase", "Unlinked").facts(),
                    object("AsteroidBase", "Linked").linked().facts())
                .counts())
        .containsExactly(
            new StarmapKindCountDto(MapObjectKind.CELESTIAL_BODY, 1, 1),
            new StarmapKindCountDto(MapObjectKind.OUTPOST, 2, 2),
            new StarmapKindCountDto(MapObjectKind.ASTEROID_BASE, 2, 1));
  }

  @Test
  @DisplayName("the systems come by name")
  void theSystemsComeByName() {
    StarmapService service =
        service(
            List.of(
                new MapSystemFacts(SYSTEM, "Stanton", true),
                new MapSystemFacts(OTHER, "Pyro", true)));

    assertThat(service.read().systems())
        .extracting(StarmapSystemDto::name)
        .containsExactly("Pyro", "Stanton");
  }

  @Test
  @DisplayName("the page learns how many points a measurement may have")
  void theStarmapCarriesTheLimitOfMeasuring() {
    assertThat(service(List.of()).read().maxMeasuringPoints()).isEqualTo(4);
  }

  private static String nameOf(MapObjectFixture object) {
    return read(object.facts()).objects().getFirst().name();
  }

  private static StarmapSystemDto read(MapObjectFacts... objects) {
    return only(starmap(new MapSystemFacts(SYSTEM, "Stanton", true), objects));
  }

  private static StarmapSystemDto only(StarmapResponse starmap) {
    assertThat(starmap.systems()).hasSize(1);
    return starmap.systems().getFirst();
  }

  private static StarmapResponse starmap(MapSystemFacts system, MapObjectFacts... objects) {
    return service(List.of(system), objects).read();
  }

  private static StarmapService service(List<MapSystemFacts> systems, MapObjectFacts... objects) {
    return new StarmapService(
        () -> new MapCatalogueFacts(systems, Arrays.asList(objects)),
        () -> new SystemGraph(List.of()),
        PROPERTIES,
        JsonMapper.builder().build());
  }
}
