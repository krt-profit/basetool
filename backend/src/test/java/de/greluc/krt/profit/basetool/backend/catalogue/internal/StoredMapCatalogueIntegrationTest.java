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

import de.greluc.krt.profit.basetool.backend.catalogue.api.City;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapEquipment;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapEquipmentFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapFactOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectVisibility;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapPlaceDetails;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapPlaceReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapRefineryYield;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapShopFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapStationLink;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapSystemFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTerminalFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapUexName;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.RefineryYield;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SpaceStation;
import de.greluc.krt.profit.basetool.backend.catalogue.api.StarmapPosition;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SurfaceType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Terminal;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShopKind;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** What the starmap reads of the stored catalogue (REQ-MAP-009, REQ-MAP-013). */
@SpringBootTest
@Transactional
class StoredMapCatalogueIntegrationTest {

  private static final String SYSTEM = "Maptest";
  private static final String FOLDER = "maptest";

  @Autowired private StoredMapCatalogue catalogue;
  @Autowired private MapPlaceReader places;
  @Autowired private EntityManager entities;

  private StarSystem system;

  @BeforeEach
  void setUp() {
    system = new StarSystem();
    system.setName(SYSTEM);
    system.setIsAvailableLive(true);
    entities.persist(system);
  }

  @Test
  @DisplayName("an object carries its names, position and star system")
  void anObjectCarriesItsNamesAndPosition() {
    StarmapObject object = stored(row -> row.setBodyRadius(1_000_000.5));

    MapObjectFacts facts = read(object);

    assertThat(facts.systemId()).isEqualTo(system.getId());
    assertThat(facts.type()).isEqualTo("Manmade");
    assertThat(facts.navIcon()).isNull();
    assertThat(facts.className()).isEqualTo("MapTest");
    assertThat(facts.name()).isEqualTo("Map Test");
    assertThat(facts.nameDe()).isEqualTo("Kartentest");
    assertThat(facts.position()).isEqualTo(new StarmapPosition(1, 2, 3));
    assertThat(facts.bodyRadius()).isEqualTo(1_000_000.5);
    assertThat(facts.visibility()).isEqualTo(MapObjectVisibility.VISIBLE);
    assertThat(facts.station()).isEqualTo(MapStationLink.NONE);
    assertThat(facts.linked()).isFalse();
    assertThat(facts.storage()).isFalse();
    assertThat(catalogue.read().systems())
        .contains(new MapSystemFacts(system.getId(), SYSTEM, true));
  }

  @Test
  @DisplayName("a planet carries the surface type an admin set")
  void aPlanetCarriesItsSurfaceType() {
    StarmapObject planet =
        stored(row -> {
          row.setType("Planet");
          row.setSurfaceType(SurfaceType.GAS);
        });

    assertThat(read(planet).surfaceType()).isEqualTo(SurfaceType.GAS);
  }

  @Test
  @DisplayName("the reasons an object is not visible stay apart")
  void theReasonsStayApart() {
    StarmapObject byGame = stored(object -> object.setHideInStarmap(true));
    StarmapObject byAdmin =
        stored(object -> object.setVisibilityOverride(StarmapVisibilityOverride.HIDDEN));
    StarmapObject retired = stored(object -> object.setP4kDeletedAt(Instant.now()));
    StarmapObject unplaced =
        stored(object -> {
          object.setPositionX(null);
          object.setPositionY(null);
          object.setPositionZ(null);
        });

    assertThat(read(byGame).visibility()).isEqualTo(MapObjectVisibility.HIDDEN_BY_RULE);
    assertThat(read(byAdmin).visibility()).isEqualTo(MapObjectVisibility.HIDDEN_BY_ADMIN);
    assertThat(read(retired).visibility()).isEqualTo(MapObjectVisibility.RETIRED);
    assertThat(read(unplaced).position()).isNull();
  }

  @Test
  @DisplayName("a linked station gives its names, its equipment and the station itself")
  void aLinkedStationGivesItsEquipment() {
    StarmapObject object = stored(_ -> {});
    station(
        object,
        station -> {
          station.setCode("MTS");
          station.setNickname("Map");
          station.setHasRefinery(true);
          station.setHasRefuel(true);
          station.setHasLoadingDock(true);
          station.setHasClinic(false);
        });

    MapObjectFacts facts = read(object);

    assertThat(facts.station()).isEqualTo(MapStationLink.STATION);
    assertThat(facts.uexNames()).containsExactly(new MapUexName("Map Station", "MTS", "Map"));
    assertThat(facts.equipment())
        .containsExactly(
            new MapEquipmentFact(MapEquipment.REFUEL, MapFactOrigin.UEX),
            new MapEquipmentFact(MapEquipment.LOADING_DOCK, MapFactOrigin.UEX));
  }

  @Test
  @DisplayName("only a live refinery terminal makes a refinery")
  void aRefineryNeedsItsTerminal() {
    StarmapObject object = stored(_ -> {});
    station(object, station -> station.setHasRefineryTerminal(true));

    assertThat(read(object).equipment())
        .containsExactly(new MapEquipmentFact(MapEquipment.REFINERY, MapFactOrigin.UEX));
  }

  @Test
  @DisplayName("a place UEX no longer has live keeps its name and loses its equipment")
  void aPlaceThatIsNotLiveHasNoEquipment() {
    StarmapObject object = stored(_ -> {});
    station(
        object,
        station -> {
          station.setHasRefuel(true);
          station.setIsAvailableLive(false);
        });

    assertThat(read(object).uexNames()).hasSize(1);
    assertThat(read(object).equipment()).isEmpty();
  }

  @Test
  @DisplayName("a station UEX marks as a jump point is a gateway")
  void aJumpPointStationIsAGateway() {
    StarmapObject object = stored(_ -> {});
    station(object, station -> station.setIsJumpPoint(true));

    assertThat(read(object).station()).isEqualTo(MapStationLink.GATEWAY);
  }

  @Test
  @DisplayName("terminals and shops stand at the object of their place, without the hidden ones")
  void terminalsAndShopsStandAtTheirPlace() {
    StarmapObject object = stored(_ -> {});
    station(object, _ -> {});
    Terminal inherited =
        terminal(terminal -> terminal.setSpaceStationName("Map Station"), "A desk");
    Terminal own = terminal(_ -> {}, "B desk");
    link("terminal", own.getId(), object);
    Terminal hidden = terminal(terminal -> terminal.setHidden(true), "C desk");
    link("terminal", hidden.getId(), object);
    Shop placed = shop("a-shop", shop -> shop.setStarmapObjectId(object.getId()));
    Shop byTerminal = shop("b-shop", _ -> {});
    update("UPDATE shop SET terminal_id = ?1 WHERE id = ?2", own.getId(), byTerminal.getId());
    shop(
        "c-shop",
        shop -> {
          shop.setStarmapObjectId(object.getId());
          shop.setP4kDeletedAt(Instant.now());
        });

    MapObjectFacts facts = read(object);

    assertThat(facts.terminals())
        .containsExactly(
            new MapTerminalFacts(inherited.getId(), "A desk", "DSK", "commodity"),
            new MapTerminalFacts(own.getId(), "B desk", "DSK", "commodity"));
    assertThat(facts.shops())
        .containsExactly(
            new MapShopFacts(placed.getId(), "a-shop", "BAR", null),
            new MapShopFacts(byTerminal.getId(), "b-shop", "BAR", own.getId()));
  }

  @Test
  @DisplayName("the details carry what UEX states, the game's texts and the refinery's yields")
  void theDetailsOfAPlace() {
    StarmapObject object =
        stored(row -> {
          row.setDescription("A station");
          row.setDescriptionDe("Eine Station");
          row.setAmenities(List.of("Hospital", "Zoo"));
        });
    station(
        object,
        station -> {
          station.setHasRefineryTerminal(true);
          station.setIsArmistice(true);
          station.setFactionName("UEE");
          station.setJurisdictionName("Hurston Dynamics");
        });
    Terminal desk = terminal(_ -> {}, "Refinery desk");
    link("terminal", desk.getId(), object);
    Material gold = yieldAt(desk, "Map Gold", 3);
    Material iron = yieldAt(desk, "Map Iron", 9);
    entities.flush();

    MapPlaceDetails details = places.details(object.getId()).orElseThrow();

    assertThat(details.armistice()).isTrue();
    assertThat(details.monitored()).isNull();
    assertThat(details.faction()).isEqualTo("UEE");
    assertThat(details.jurisdiction()).isEqualTo("Hurston Dynamics");
    assertThat(details.description()).isEqualTo("A station");
    assertThat(details.descriptionDe()).isEqualTo("Eine Station");
    assertThat(details.furtherAmenities()).containsExactly("Zoo");
    assertThat(details.facts().equipment())
        .extracting(MapEquipmentFact::equipment)
        .containsExactly(MapEquipment.REFINERY, MapEquipment.HOSPITAL);
    assertThat(details.refineryYields())
        .containsExactly(
            new MapRefineryYield(iron.getId(), "Map Iron", null, 9, 8, null),
            new MapRefineryYield(gold.getId(), "Map Gold", null, 3, 2, null));
  }

  @Test
  @DisplayName("a place without a refinery has no yields, and an unknown object no details")
  void onlyARefineryHasYields() {
    StarmapObject object = stored(_ -> {});
    Terminal desk = terminal(_ -> {}, "Closed desk");
    link("terminal", desk.getId(), object);
    yieldAt(desk, "Map Tin", 5);
    entities.flush();

    assertThat(places.details(object.getId()).orElseThrow().refineryYields()).isEmpty();
    assertThat(places.details(UUID.randomUUID())).isEmpty();
  }

  private Material yieldAt(Terminal terminal, String name, int bonus) {
    Material material = new Material();
    material.setName(name);
    material.setType(MaterialType.RAW);
    entities.persist(material);
    RefineryYield row = new RefineryYield();
    row.setTerminal(terminal);
    row.setMaterial(material);
    row.setYieldBonus(bonus);
    row.setYieldBonusWeek(bonus - 1);
    entities.persist(row);
    return material;
  }

  @Test
  @DisplayName("a storage place taken out of the pickers still names its object")
  void aHiddenStoragePlaceNamesItsObject() {
    StarmapObject object = stored(_ -> {});
    Location location = new Location();
    location.setId(object.getId());
    location.setName("Lager Maptest");
    location.setHidden(true);
    entities.persist(location);

    assertThat(read(object).storagePlace()).isEqualTo("Lager Maptest");
  }

  @Test
  @DisplayName("an object outside every system folder lies where UEX or its parent does")
  void theSystemComesFromUexOrTheParent() {
    StarmapObject linked = stored(object -> object.setStarSystem(null));
    City city = new City();
    city.setName("Map City");
    city.setStarSystemName(SYSTEM);
    entities.persist(city);
    link("city", city.getId(), linked);
    StarmapObject child =
        stored(object -> {
          object.setStarSystem("nowhere");
          object.setParentId(linked.getId());
        });
    StarmapObject lost = stored(object -> object.setStarSystem(null));

    assertThat(read(linked).systemId()).isEqualTo(system.getId());
    assertThat(read(child).systemId()).isEqualTo(system.getId());
    assertThat(read(lost).systemId()).isNull();
  }

  /** Reads an object with all others and checks that reading it alone says the same. */
  private MapObjectFacts read(StarmapObject object) {
    entities.flush();
    MapObjectFacts facts =
        catalogue.read().objects().stream()
            .filter(candidate -> candidate.id().equals(object.getId()))
            .findAny()
            .orElseThrow();
    assertThat(catalogue.find(object.getId())).contains(facts);
    return facts;
  }

  private StarmapObject stored(Consumer<StarmapObject> changes) {
    StarmapObject object = new StarmapObject();
    object.setP4kUuid(UUID.randomUUID());
    object.setClassName("MapTest");
    object.setName("Map Test");
    object.setNameDe("Kartentest");
    object.setType("Manmade");
    object.setStarSystem(FOLDER);
    object.setPositionX(1.0);
    object.setPositionY(2.0);
    object.setPositionZ(3.0);
    object.setHideInStarmap(false);
    changes.accept(object);
    entities.persist(object);
    entities.flush();
    return object;
  }

  private void station(StarmapObject object, Consumer<SpaceStation> changes) {
    SpaceStation station = new SpaceStation();
    station.setName("Map Station");
    station.setStarSystemName(SYSTEM);
    changes.accept(station);
    entities.persist(station);
    link("space_station", station.getId(), object);
  }

  private void link(String table, UUID id, StarmapObject object) {
    update("UPDATE " + table + " SET starmap_object_id = ?1 WHERE id = ?2", object.getId(), id);
  }

  private void update(String sql, UUID value, UUID id) {
    entities.flush();
    assertThat(
            entities
                .createNativeQuery(sql)
                .setParameter(1, value)
                .setParameter(2, id)
                .executeUpdate())
        .isEqualTo(1);
  }

  private Terminal terminal(Consumer<Terminal> changes, String name) {
    Terminal terminal = new Terminal();
    terminal.setName(name);
    terminal.setCode("DSK");
    terminal.setType("commodity");
    terminal.setStarSystemName(SYSTEM);
    changes.accept(terminal);
    entities.persist(terminal);
    return terminal;
  }

  private Shop shop(String key, Consumer<Shop> changes) {
    Shop shop = new Shop();
    shop.setShopKey(key);
    shop.setP4kUuid(UUID.randomUUID());
    shop.setKind(P4kShopKind.BAR);
    changes.accept(shop);
    entities.persist(shop);
    return shop;
  }
}
