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

import de.greluc.krt.profit.basetool.backend.catalogue.api.City;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapEquipment;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapEquipmentFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapFactOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectPresence;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectVisibility;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapPlaceDetails;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapPlaceReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapPresenceReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapRefineryYield;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapShopFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapStationLink;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapSystemFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTerminalFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTerminalKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapUexName;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.RefineryYield;
import de.greluc.krt.profit.basetool.backend.catalogue.api.StarmapPosition;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SurfaceType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Terminal;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.Nullable;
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

  @Autowired private StoredMapCatalogue catalogue;
  @Autowired private MapPresenceReader presence;
  @Autowired private MapPlaceReader places;
  @Autowired private StarmapObjectRedirectRepository redirects;
  @Autowired private EntityManager entities;

  private StoredMapRows rows;
  private StarSystem system;

  @BeforeEach
  void setUp() {
    rows = new StoredMapRows(entities);
    system = rows.system();
  }

  @Test
  @DisplayName("an object carries its names, position and star system")
  void anObjectCarriesItsNamesAndPosition() {
    StarmapObject object =
        rows.stored(row -> {
          row.setNavIcon("LandingZone");
          row.setBodyRadius(1_000_000.5);
        });

    MapObjectFacts facts = read(object);

    assertThat(facts.systemId()).isEqualTo(system.getId());
    assertThat(facts.type()).isEqualTo("Manmade");
    assertThat(facts.navIcon()).isEqualTo("LandingZone");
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
        .contains(new MapSystemFacts(system.getId(), StoredMapRows.SYSTEM, true));
  }

  @Test
  @DisplayName("the id a merged or moved object gave up leads to that object, any other nowhere")
  void aFormerIdLeadsToItsObject() {
    StarmapObject object = rows.stored(_ -> {});
    UUID formerId = UUID.randomUUID();
    redirects.alias(formerId, object.getId());

    assertThat(catalogue.redirectOf(formerId)).contains(object.getId());
    assertThat(catalogue.redirectOf(object.getId())).isEmpty();
    assertThat(catalogue.redirectOf(UUID.randomUUID())).isEmpty();
  }

  @Test
  @DisplayName("a planet carries the surface type an admin set")
  void aPlanetCarriesItsSurfaceType() {
    StarmapObject planet =
        rows.stored(row -> {
          row.setType("Planet");
          row.setSurfaceType(SurfaceType.GAS);
        });

    assertThat(read(planet).surfaceType()).isEqualTo(SurfaceType.GAS);
  }

  @Test
  @DisplayName("the reasons an object is not visible stay apart")
  void theReasonsStayApart() {
    StarmapObject byGame = rows.stored(object -> object.setHideInStarmap(true));
    StarmapObject byAdmin =
        rows.stored(object -> object.setVisibilityOverride(StarmapVisibilityOverride.HIDDEN));
    StarmapObject retired = rows.stored(object -> object.setP4kDeletedAt(Instant.now()));
    StarmapObject unplaced =
        rows.stored(object -> {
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
    StarmapObject object = rows.stored(_ -> {});
    rows.station(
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
    StarmapObject object = rows.stored(_ -> {});
    rows.station(object, station -> station.setHasRefineryTerminal(true));

    assertThat(read(object).equipment())
        .containsExactly(new MapEquipmentFact(MapEquipment.REFINERY, MapFactOrigin.UEX));
  }

  @Test
  @DisplayName("a place UEX no longer has live keeps its name and loses its equipment")
  void aPlaceThatIsNotLiveHasNoEquipment() {
    StarmapObject object = rows.stored(_ -> {});
    rows.station(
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
    StarmapObject object = rows.stored(_ -> {});
    rows.station(object, station -> station.setIsJumpPoint(true));

    assertThat(read(object).station()).isEqualTo(MapStationLink.GATEWAY);
  }

  @Test
  @DisplayName("terminals and shops stand at the object of their place, without the hidden ones")
  void terminalsAndShopsStandAtTheirPlace() {
    StarmapObject object = rows.stored(_ -> {});
    rows.station(object, _ -> {});
    Terminal inherited =
        rows.terminal(terminal -> terminal.setSpaceStationName("Map Station"), "A desk");
    Terminal own = rows.terminal(_ -> {}, "B desk");
    rows.link("terminal", own.getId(), object);
    Terminal hidden = rows.terminal(terminal -> terminal.setHidden(true), "C desk");
    rows.link("terminal", hidden.getId(), object);
    Shop placed = rows.shop("a-shop", shop -> shop.setStarmapObjectId(object.getId()));
    Shop byTerminal = rows.shop("b-shop", _ -> {});
    rows.update("UPDATE shop SET terminal_id = ?1 WHERE id = ?2", own.getId(), byTerminal.getId());
    rows.shop(
        "c-shop",
        shop -> {
          shop.setStarmapObjectId(object.getId());
          shop.setP4kDeletedAt(Instant.now());
        });

    MapObjectFacts facts = read(object);

    assertThat(facts.terminals())
        .containsExactly(
            new MapTerminalFacts(inherited.getId(), "A desk", "DSK", MapTerminalKind.COMMODITY),
            new MapTerminalFacts(own.getId(), "B desk", "DSK", MapTerminalKind.COMMODITY));
    assertThat(facts.shops())
        .containsExactly(
            new MapShopFacts(placed.getId(), "a-shop", "a-shop", "BAR", null),
            new MapShopFacts(byTerminal.getId(), "B desk", "b-shop", "BAR", own.getId()));
  }

  @Test
  @DisplayName("an unlinked shop has its tidied name, and carries that of the game for the search")
  void anUnlinkedShopHasItsTidiedName() {
    StarmapObject object = rows.stored(row -> row.setName("New Harbour"));
    rows.shop(
        "key",
        shop -> {
          shop.setStarmapObjectId(object.getId());
          shop.setRegistryName("L_TDD_Transfers_NewHarbour");
        });

    assertThat(read(object).shops())
        .extracting(MapShopFacts::name, MapShopFacts::gameName)
        .containsExactly(tuple("TDD Transfers", "L_TDD_Transfers_NewHarbour"));
  }

  @Test
  @DisplayName("a shop stands once, where its shown terminal does")
  void aShopStandsWhereItsShownTerminalDoes() {
    StarmapObject moon = rows.stored(_ -> {});
    StarmapObject settlement = rows.stored(object -> object.setParentId(moon.getId()));
    rows.station(settlement, _ -> {});
    Terminal arms = atSettlement("Arms desk", terminal -> terminal.setType("item"));
    Terminal trade = atSettlement("Trade desk", _ -> {});
    Terminal hidden = atSettlement("Hidden desk", terminal -> terminal.setHidden(true));
    Terminal unplaced =
        rows.terminal(terminal -> terminal.setStarSystemName("Elsewhere"), "Lost desk");
    Shop withArms = shopAt(moon, "arms", arms);
    Shop withTrade = shopAt(moon, "trade", trade);
    Shop withHidden = shopAt(moon, "hidden", hidden);
    Shop withUnplaced = shopAt(moon, "unplaced", unplaced);
    Shop byHidden = shopAt(null, "by-hidden", hidden);
    Shop alone = rows.shop("z-alone", shop -> shop.setStarmapObjectId(moon.getId()));

    assertThat(read(settlement).shops())
        .extracting(MapShopFacts::id)
        .containsExactly(withArms.getId(), byHidden.getId(), withTrade.getId());
    assertThat(read(moon).shops())
        .extracting(MapShopFacts::id)
        .containsExactly(withHidden.getId(), withUnplaced.getId(), alone.getId());
  }

  private Terminal atSettlement(String name, Consumer<Terminal> changes) {
    return rows.terminal(
        changes.andThen(terminal -> terminal.setSpaceStationName("Map Station")), name);
  }

  private Shop shopAt(@Nullable StarmapObject place, String key, Terminal terminal) {
    Shop shop = rows.shop(key, row -> row.setStarmapObjectId(place == null ? null : place.getId()));
    rows.update("UPDATE shop SET terminal_id = ?1 WHERE id = ?2", terminal.getId(), shop.getId());
    return shop;
  }

  @Test
  @DisplayName("a terminal stands at its nearest linked place, and nowhere by an ambiguous name")
  void aTerminalStandsAtItsNearestPlace() {
    StarmapObject moon = rows.stored(_ -> {});
    Moon named = new Moon();
    named.setName("Map Moon");
    named.setStarSystemName(StoredMapRows.SYSTEM);
    entities.persist(named);
    rows.link("moon", named.getId(), moon);
    StarmapObject one = rows.stored(_ -> {});
    StarmapObject other = rows.stored(_ -> {});
    rows.station(one, station -> station.setName("Map Únique"));
    rows.station(one, station -> station.setName("Twin"));
    rows.station(other, station -> station.setName("Twin"));
    Consumer<Terminal> onMoon = terminal -> terminal.setMoonName("Map Moon");
    Terminal near =
        rows.terminal(
            onMoon.andThen(terminal -> terminal.setSpaceStationName("map unique")), "Near desk");
    Terminal twin =
        rows.terminal(
            onMoon.andThen(terminal -> terminal.setSpaceStationName("Twin")), "Twin desk");

    assertThat(read(one).terminals())
        .extracting(MapTerminalFacts::id)
        .containsExactly(near.getId());
    assertThat(read(other).terminals()).isEmpty();
    assertThat(read(moon).terminals())
        .extracting(MapTerminalFacts::id)
        .containsExactly(twin.getId());
  }

  @Test
  @DisplayName("what UEX states about a place it no longer has live does not count")
  void aPlaceThatIsNotLiveStatesNothing() {
    StarmapObject object = rows.stored(_ -> {});
    rows.station(
        object,
        station -> {
          station.setName("Gone");
          station.setIsAvailableLive(false);
          station.setIsArmistice(true);
          station.setIsMonitored(true);
          station.setFactionName("UEE");
          station.setJurisdictionName("UEE");
        });
    rows.station(object, station -> station.setIsMonitored(false));
    entities.flush();

    MapPlaceDetails details = places.details(object.getId()).orElseThrow();

    assertThat(details.armistice()).isNull();
    assertThat(details.monitored()).isFalse();
    assertThat(details.faction()).isNull();
    assertThat(details.jurisdiction()).isNull();
  }

  @Test
  @DisplayName("the details carry what UEX states, the game's texts and the refinery's yields")
  void theDetailsOfAPlace() {
    StarmapObject object =
        rows.stored(row -> {
          row.setDescription("A station");
          row.setDescriptionDe("Eine Station");
          row.setAmenities(List.of("Hospital", "Zoo"));
        });
    rows.station(
        object,
        station -> {
          station.setHasRefineryTerminal(true);
          station.setIsArmistice(true);
          station.setFactionName("UEE");
          station.setJurisdictionName("Hurston Dynamics");
        });
    Terminal desk = rows.terminal(_ -> {}, "Refinery desk");
    rows.link("terminal", desk.getId(), object);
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
  @DisplayName("the archive's name of the jurisdiction leads, and UEX names it where it has none")
  void theArchiveNamesTheJurisdictionBeforeUex() {
    StarmapObject named =
        rows.stored(row -> {
          row.setJurisdictionName("People's Alliance");
          row.setJurisdictionNameDe("Volksbund");
        });
    StarmapObject englishOnly = rows.stored(row -> row.setJurisdictionName("Ungoverned"));
    StarmapObject unnamed = rows.stored(row -> row.setJurisdiction("derived"));
    for (StarmapObject object : List.of(named, englishOnly, unnamed)) {
      rows.station(object, station -> station.setJurisdictionName("UEE"));
    }
    entities.flush();

    assertThat(List.of(named, englishOnly, unnamed))
        .extracting(object -> places.details(object.getId()).orElseThrow())
        .extracting(MapPlaceDetails::jurisdiction, MapPlaceDetails::jurisdictionDe)
        .containsExactly(
            tuple("People's Alliance", "Volksbund"), tuple("Ungoverned", null), tuple("UEE", null));
  }

  @Test
  @DisplayName("a place without a refinery has no yields, and an unknown object no details")
  void onlyARefineryHasYields() {
    StarmapObject object = rows.stored(_ -> {});
    Terminal desk = rows.terminal(_ -> {}, "Closed desk");
    rows.link("terminal", desk.getId(), object);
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
    StarmapObject object = rows.stored(_ -> {});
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
    StarmapObject linked = rows.stored(object -> object.setStarSystem(null));
    City city = new City();
    city.setName("Map City");
    city.setStarSystemName(StoredMapRows.SYSTEM);
    entities.persist(city);
    rows.link("city", city.getId(), linked);
    StarmapObject child =
        rows.stored(object -> {
          object.setStarSystem("nowhere");
          object.setParentId(linked.getId());
        });
    StarmapObject lost = rows.stored(object -> object.setStarSystem(null));

    assertThat(read(linked).systemId()).isEqualTo(system.getId());
    assertThat(read(child).systemId()).isEqualTo(system.getId());
    assertThat(read(lost).systemId()).isNull();
  }

  @Test
  @DisplayName("the presence of single objects is that of the whole starmap")
  void thePresenceOfSingleObjectsIsThatOfTheWholeStarmap() {
    StarmapObject linked = rows.stored(object -> object.setStarSystem(null));
    rows.station(linked, _ -> {});
    StarmapObject storage = rows.stored(object -> object.setHideInStarmap(true));
    Location location = new Location();
    location.setId(storage.getId());
    location.setName("Lager Maptest");
    entities.persist(location);
    StarmapObject below =
        rows.stored(object -> {
          object.setStarSystem(null);
          object.setPositionX(null);
          object.setPositionY(null);
          object.setPositionZ(null);
          object.setParentId(linked.getId());
        });
    StarmapObject byAdmin =
        rows.stored(object -> object.setVisibilityOverride(StarmapVisibilityOverride.HIDDEN));
    StarmapObject retired = rows.stored(object -> object.setP4kDeletedAt(Instant.now()));
    StarmapObject lost = rows.stored(object -> object.setStarSystem(null));
    List<StarmapObject> asked = List.of(linked, storage, below, byAdmin, retired, lost);
    List<MapObjectPresence> expected =
        asked.stream().map(object -> read(object).presence()).toList();

    Set<UUID> ids =
        Stream.concat(asked.stream().map(StarmapObject::getId), Stream.of(UUID.randomUUID()))
            .collect(Collectors.toSet());

    assertThat(presence.presenceOf(ids)).containsExactlyInAnyOrderElementsOf(expected);
    assertThat(expected.getFirst())
        .isEqualTo(
            new MapObjectPresence(
                linked.getId(),
                system.getId(),
                MapObjectVisibility.HIDDEN_BY_RULE,
                true,
                true,
                false));
    assertThat(presence.presenceOf(Set.of(UUID.randomUUID()))).isEmpty();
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
}
