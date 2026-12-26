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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CityRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Terminal;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * A preview links shops, storage places and factions over the starmap, the terminal links and the
 * names the same run writes, as its APPLY does (REQ-P4K-007, REQ-P4K-043).
 */
@SpringBootTest
@Transactional
class P4kPlaceParityImportTest {

  private static final UUID SYSTEM = UUID.fromString("5d000000-0000-4000-8000-000000000011");
  private static final UUID ARCCORP = UUID.fromString("5d000000-0000-4000-8000-000000000012");
  private static final UUID AREA18 = UUID.fromString("5d000000-0000-4000-8000-000000000013");
  private static final UUID PLAZA = UUID.fromString("5d000000-0000-4000-8000-000000000014");

  /** A faction reputation of the fixture. */
  private static final UUID GUILD = UUID.fromString("6fe6526a-4ae0-44ec-a5b7-4a1a7f8bdc97");

  private static final int UEX_FACTION = 990_777;

  /** The key of the test shop; its last element is the shop entity. */
  private static final String KEY =
      "5d000000-0000-4000-8000-0000000000a1,5d000000-0000-4000-8000-0000000000a2";

  /** The GUID the city's object returns under. */
  private static final UUID RETURNED = UUID.fromString("5a000000-0000-4000-8000-0000000000f7");

  /** Enough objects for one vanished object to stay below the mass guard. */
  private static final int FILLERS = 40;

  private static final String CITY = "Krt Parity Area18";
  private static final String PLANET = "Krt Parity ArcCorp";

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobs;
  @Autowired private P4kImportChangeRepository changes;
  @Autowired private StarSystemRepository starSystems;
  @Autowired private PlanetRepository planets;
  @Autowired private CityRepository cities;
  @Autowired private TerminalRepository terminals;
  @Autowired private FactionRepository factions;
  @Autowired private StarmapObjectRepository objects;
  @Autowired private LocationService locations;
  @Autowired private EntityManager entityManager;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobs);
    P4kStarmapFixtures fixtures = new P4kStarmapFixtures(starSystems, planets, cities);
    fixtures.starSystem(P4kStarmapFixtures.SYSTEM, true);
    fixtures.planet(PLANET, P4kStarmapFixtures.SYSTEM);
    fixtures.city(CITY, P4kStarmapFixtures.SYSTEM, PLANET);
    Terminal terminal = new Terminal();
    terminal.setName("Cubby Blast - " + CITY);
    terminal.setStarSystemName(P4kStarmapFixtures.SYSTEM);
    terminal.setPlanetName(PLANET);
    terminal.setCityName(CITY);
    terminals.saveAndFlush(terminal);
  }

  @Test
  void aNewShopAtANewPlace_findsTheTerminalTheRunLinksToThePlace() {
    assertThat(assertPreviewAgrees(catalogue(shop(P4kShopFixtures.CUBBY_BLAST, PLAZA), all())))
        .noneMatch(row -> row.startsWith("SHOP UNMATCHED"));
  }

  @Test
  void aShopMovingToANewPlace_findsTheTerminalTheRunLinksToThePlace() {
    apply(catalogue(shop(P4kShopFixtures.CUBBY_BLAST, ARCCORP), system(), planet()));

    assertThat(assertPreviewAgrees(catalogue(shop(P4kShopFixtures.CUBBY_BLAST, AREA18), all())))
        .anyMatch(row -> row.startsWith("SHOP CHANGED") && row.contains("starmap_object_id"))
        .noneMatch(row -> row.startsWith("SHOP UNMATCHED"));
  }

  @Test
  void aShopTheRunRenames_findsTheTerminalOfItsNewName() {
    apply(catalogue(shop("Krt_Unnamed", AREA18), all()));

    assertThat(assertPreviewAgrees(catalogue(shop(P4kShopFixtures.CUBBY_BLAST, AREA18), all())))
        .anyMatch(row -> row.startsWith("SHOP CHANGED") && row.contains("registry_name"))
        .noneMatch(row -> row.startsWith("SHOP UNMATCHED"));
  }

  @Test
  void aShopAtAStoragePlaceMovingToANewGuid_keepsItsTerminal() {
    ObjectNode before = catalogue(shop(P4kShopFixtures.CUBBY_BLAST, AREA18), withFillers(city()));
    apply(before);
    locations.createLocation(
        P4kStarmapFixtures.placeOn(
            objects.findByP4kUuid(AREA18).orElseThrow(), "Krt Parity Depot"));
    apply(before);

    assertThat(
            assertPreviewAgrees(
                catalogue(
                    shop(P4kShopFixtures.CUBBY_BLAST, RETURNED), withFillers(cityOf(RETURNED)))))
        .anyMatch(row -> row.startsWith("STARMAP_OBJECT CHANGED") && row.contains("p4k_uuid"))
        .noneMatch(row -> row.startsWith("SHOP UNMATCHED"))
        .noneMatch(row -> row.contains("terminal_id"));
  }

  @Test
  void aStoragePlacesObjectTheRunRenames_isReviewedUnderItsNewClass() {
    apply(catalogue(shop(P4kShopFixtures.CUBBY_BLAST, AREA18), all()));
    locations.createLocation(
        P4kStarmapFixtures.placeOn(
            objects.findByP4kUuid(AREA18).orElseThrow(), "Krt Parity Depot"));
    ObjectNode renamed = city();
    renamed.put("className", "Krt_Parity_Renamed");
    ObjectNode root =
        catalogue(shop(P4kShopFixtures.CUBBY_BLAST, AREA18), system(), planet(), renamed, plaza());

    assertThat(assertPreviewAgrees(root))
        .anyMatch(row -> row.startsWith("STARMAP_OBJECT REVIEW Krt_Parity_Renamed"));
  }

  @Test
  void aFactionTheRunRenames_findsTheUexFactionOfItsNewName() {
    ObjectNode root = catalogue(shop(P4kShopFixtures.CUBBY_BLAST, AREA18), all());
    apply(root);
    Faction faction = new Faction();
    faction.setIdFaction(UEX_FACTION);
    faction.setName("Krt Parity Guild");
    factions.saveAndFlush(faction);
    ObjectNode guild =
        P4kReducedRecords.row(root, "definitions.factionReputations", "guid", GUILD.toString());
    P4kReducedRecords.translate(root, guild, "displayName", "en", "Krt Parity Guild");
    String className = P4kReducedRecords.text(guild, "className");

    assertThat(assertPreviewAgrees(root))
        .noneMatch(row -> row.startsWith("FACTION_REPUTATION UNMATCHED " + className));
  }

  /**
   * Builds the fixture with the given starmap objects and one shop with an item list.
   *
   * @param shop the shop
   * @param places the starmap objects
   * @return the catalogue tree
   */
  @NotNull
  private static ObjectNode catalogue(@NotNull ObjectNode shop, @NotNull ObjectNode... places) {
    ObjectNode root = P4kStarmapFixtures.catalogue(places);
    ArrayNode shops = P4kShopFixtures.shops(root);
    shops.removeAll();
    shops.add(shop);
    return root;
  }

  @NotNull
  private static ObjectNode shop(@NotNull String registryName, @Nullable UUID place) {
    return P4kShopFixtures.withItems(
        P4kShopFixtures.shop(KEY, registryName, place), P4kShopFixtures.HEAVY_ARMOUR);
  }

  @NotNull
  private static ObjectNode[] all() {
    return new ObjectNode[] {system(), planet(), city(), plaza()};
  }

  @NotNull
  private static ObjectNode system() {
    return P4kStarmapFixtures.object(SYSTEM, "SolarSystem", P4kStarmapFixtures.SYSTEM, null);
  }

  @NotNull
  private static ObjectNode planet() {
    return P4kStarmapFixtures.object(ARCCORP, "Planet", PLANET, SYSTEM);
  }

  @NotNull
  private static ObjectNode city() {
    return cityOf(AREA18);
  }

  @NotNull
  private static ObjectNode cityOf(@NotNull UUID guid) {
    return P4kStarmapFixtures.object(guid, "LandingZone", CITY, ARCCORP);
  }

  /** The system, the planet and a city with enough outposts to lose the city's object. */
  @NotNull
  private static ObjectNode[] withFillers(@NotNull ObjectNode city) {
    return Stream.concat(
            Stream.of(system(), planet(), city),
            IntStream.range(0, FILLERS)
                .mapToObj(index ->
                    P4kStarmapFixtures.object(
                        new UUID(FILLERS, index),
                        "Outpost",
                        "Krt Parity Filler " + index,
                        ARCCORP)))
        .toArray(ObjectNode[]::new);
  }

  @NotNull
  private static ObjectNode plaza() {
    return P4kStarmapFixtures.object(PLAZA, "Manmade", "Krt Parity Plaza", AREA18);
  }

  private void apply(@NotNull ObjectNode root) {
    runs.apply(P4kTestCatalogues.bytes(root), true);
  }

  @NotNull
  private List<String> assertPreviewAgrees(@NotNull ObjectNode root) {
    return new P4kPreviewParity(runs, changes, entityManager).assertAgrees(root);
  }
}
