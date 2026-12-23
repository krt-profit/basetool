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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LandingPadSize;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The starmap objects are imported by GUID into a tree, P4K-only objects included, and the import
 * never makes a storage place (REQ-P4K-034, REQ-P4K-036).
 */
@SpringBootTest
@Transactional
class P4kStarmapImportTest {

  private static final UUID SYSTEM = UUID.fromString("5a000000-0000-4000-8000-000000000001");
  private static final UUID PLANET = UUID.fromString("5a000000-0000-4000-8000-000000000002");
  private static final UUID JUMP_POINT = UUID.fromString("5a000000-0000-4000-8000-000000000003");

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private StarmapObjectRepository objectRepository;
  @Autowired private LocationRepository locationRepository;
  @Autowired private P4kImportChangeRepository changeRepository;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  private StarmapObject stored(UUID guid) {
    return objectRepository.findByP4kUuid(guid).orElseThrow();
  }

  @Test
  void anObjectGetsItsParent_whateverTheOrderOfTheRecords() {
    runs.apply(
        P4kTestCatalogues.bytes(
            P4kStarmapFixtures.catalogue(
                P4kStarmapFixtures.object(PLANET, "Planet", "Krt Hurston", SYSTEM),
                P4kStarmapFixtures.object(SYSTEM, "SolarSystem", "Krt Stanton", null))),
        false);

    StarmapObject planet = stored(PLANET);
    assertThat(planet.getParentId()).isEqualTo(stored(SYSTEM).getId());
    assertThat(planet.getType()).isEqualTo("Planet");
    assertThat(planet.getName()).isEqualTo("Krt Hurston");
    assertThat(planet.getNameDe()).isEqualTo("Krt Hurston (DE)");
    assertThat(planet.hasPosition()).isTrue();
    assertThat(planet.getP4kSeenRunId()).isNotNull();
  }

  @Test
  void aJumpPointWithoutUex_isImported_andIsNoTradeOrStoragePlace() {
    long locations = locationRepository.count();

    P4kImportResultDto result =
        runs.apply(
            P4kTestCatalogues.bytes(
                P4kStarmapFixtures.catalogue(
                    P4kStarmapFixtures.object(JUMP_POINT, "Anomaly", "Krt Pyro Gateway", null))),
            false);

    assertThat(stored(JUMP_POINT).getType()).isEqualTo("Anomaly");
    assertThat(locationRepository.count()).isEqualTo(locations);
    assertThat(result.starmapObjects()).isNotNull();
    assertThat(result.starmapObjects().created()).isEqualTo(1);
  }

  @Test
  void anApply_storesTheQuantumTravelFacts_andALaterOneClearsWhatTheCatalogueNoLongerStates() {
    ObjectNode planet = P4kStarmapFixtures.object(PLANET, "Planet", "Krt Hurston", null);
    planet.put("blockTravel", false);
    planet.putObject("quantumTravelData").put("obstructionRadius", 1009.5).put("arrivalRadius", 0);
    runs.apply(P4kTestCatalogues.bytes(P4kStarmapFixtures.catalogue(planet)), false);

    StarmapObject stored = stored(PLANET);
    assertThat(stored.getObstructionRadius()).isEqualTo(1009.5);
    assertThat(stored.getArrivalRadius()).isZero();
    assertThat(stored.getAdoptionRadius()).isNull();
    assertThat(stored.getBlockTravel()).isFalse();
    assertThat(stored.getP4kValueOrigins().originOf("arrival_radius", 0.0))
        .isEqualTo(P4kValueOrigin.ENCRYPTED);

    planet.remove("quantumTravelData");
    UUID runId =
        runs.apply(P4kTestCatalogues.bytes(P4kStarmapFixtures.catalogue(planet)), false).runId();

    assertThat(stored(PLANET).getObstructionRadius()).isNull();
    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change -> "obstruction_radius".equals(change.getFieldName()))
        .singleElement()
        .satisfies(change -> {
          assertThat(change.getOldValue()).isEqualTo("1009.5");
          assertThat(change.getNewValue()).isNull();
        });
  }

  @Test
  void aJumpGate_takesItsShipSize_andKeepsItWhileTheCatalogueStatesNone() {
    ObjectNode gate = P4kStarmapFixtures.object(JUMP_POINT, "JumpPoint", "Krt Pyro Gateway", null);
    runs.apply(P4kTestCatalogues.bytes(P4kStarmapFixtures.withGate(gate, "L")), false);

    assertThat(stored(JUMP_POINT).getLargestShipSize()).isEqualTo(LandingPadSize.L);

    runs.apply(P4kTestCatalogues.bytes(P4kStarmapFixtures.catalogue(gate)), false);

    StarmapObject kept = stored(JUMP_POINT);
    assertThat(kept.getLargestShipSize()).isEqualTo(LandingPadSize.L);
    assertThat(kept.getP4kValueOrigins().originOf("largest_ship_size", LandingPadSize.L)).isNull();
  }

  @Test
  void anUnknownShipSize_isReported_andLeavesTheTunnelWithoutOne() {
    ObjectNode gate = P4kStarmapFixtures.object(JUMP_POINT, "JumpPoint", "Krt Pyro Gateway", null);

    P4kImportResultDto result =
        runs.apply(P4kTestCatalogues.bytes(P4kStarmapFixtures.withGate(gate, "TINY")), false);

    assertThat(stored(JUMP_POINT).getLargestShipSize()).isNull();
    assertThat(result.starmapObjects().unknownValues()).isEqualTo(1);
  }

  @Test
  void anApply_storesTheProfileOfAnObject_andAChangedOneIsAChangedRow() {
    ObjectNode planet = profiled("Krt Clinic", "Krt Garage");
    runs.apply(P4kTestCatalogues.bytes(withAmenities(planet)), false);

    StarmapObject stored = stored(PLANET);
    assertThat(stored.getAmenities()).containsExactly("Krt Clinic", "Krt Garage");
    assertThat(stored.getAffiliation()).isEqualTo("headhunters");
    assertThat(stored.getJurisdiction()).isEqualTo("crusaderindustries");
    assertThat(stored.getBodyRadius()).isEqualTo(325000.0);
    assertThat(stored.getDescription()).isEqualTo("Krt lore");
    assertThat(stored.getDescriptionDe()).isEqualTo("Krt Lore (DE)");

    ObjectNode changed = profiled("Krt Garage", "Krt Clinic");
    changed.remove("jurisdiction");
    ((ObjectNode) changed.get("description")).put("en", "Krt new lore");
    UUID runId = runs.apply(P4kTestCatalogues.bytes(withAmenities(changed)), false).runId();

    assertThat(stored(PLANET).getAmenities()).containsExactly("Krt Garage", "Krt Clinic");
    assertThat(stored(PLANET).getJurisdiction()).isNull();
    assertThat(stored(PLANET).getDescription()).isEqualTo("Krt new lore");
    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change -> PLANET.equals(change.getGuid()))
        .extracting(
            P4kImportChange::getFieldName,
            P4kImportChange::getOldValue,
            P4kImportChange::getNewValue)
        .containsExactlyInAnyOrder(
            tuple("amenities", "Krt Clinic, Krt Garage", "Krt Garage, Krt Clinic"),
            tuple("jurisdiction", "crusaderindustries", null),
            tuple("description", null, null));
  }

  @Test
  void aDescriptionThatIsNothingButAGameMarker_isNoDescription() {
    ObjectNode planet = profiled("Krt Clinic");
    ((ObjectNode) planet.get("description")).put("en", "$%/3.0_N/A").put("de", "$%/3.0_N/A");

    runs.apply(P4kTestCatalogues.bytes(withAmenities(planet)), false);

    assertThat(stored(PLANET).getDescription()).isNull();
    assertThat(stored(PLANET).getDescriptionDe()).isNull();
    assertThat(stored(PLANET).getP4kValueOrigins().columns()).doesNotContainKey("description");
  }

  @Test
  void amenitiesTheCatalogueCannotName_keepTheStoredOnes() {
    runs.apply(P4kTestCatalogues.bytes(withAmenities(profiled("Krt Clinic"))), false);

    runs.apply(
        P4kTestCatalogues.bytes(P4kStarmapFixtures.catalogue(profiled("Krt Clinic"))), false);

    assertThat(stored(PLANET).getAmenities()).containsExactly("Krt Clinic");
  }

  /**
   * Builds the planet with a profile whose amenities are linked by a GUID derived from their name.
   *
   * @param amenities the names of its amenities
   * @return the record
   */
  @NotNull
  private static ObjectNode profiled(@NotNull String... amenities) {
    ObjectNode planet = P4kStarmapFixtures.object(PLANET, "Planet", "Krt Hurston", null);
    ArrayNode links = planet.putArray("amenities");
    for (String amenity : amenities) {
      links.addObject().put("guid", amenityGuid(amenity)).put("recordPath", "records/amenities");
    }
    planet
        .putObject("affiliation")
        .put("guid", SYSTEM.toString())
        .put("recordPath", "records/factions_legacy/headhunters");
    planet
        .putObject("jurisdiction")
        .put("guid", SYSTEM.toString())
        .put("recordPath", "records/jurisdictions/stanton/crusaderindustries");
    planet.put("planetRadius", 325000);
    planet
        .putObject("description")
        .put("key", "@krt_hurston_desc")
        .put("en", "Krt lore")
        .put("de", "Krt Lore (DE)");
    return planet;
  }

  /**
   * Builds the catalogue of one object and the amenity types it links to.
   *
   * @param object the object
   * @return the catalogue tree
   */
  @NotNull
  private static ObjectNode withAmenities(@NotNull ObjectNode object) {
    ObjectNode root = P4kStarmapFixtures.catalogue(object);
    ArrayNode types = P4kReducedRecords.rows(root, "definitions.starmapAmenities");
    for (String name : List.of("Krt Clinic", "Krt Garage")) {
      types.addObject().put("guid", amenityGuid(name)).put("name", name);
    }
    return root;
  }

  @NotNull
  private static String amenityGuid(@NotNull String name) {
    return UUID.nameUUIDFromBytes(name.getBytes(UTF_8)).toString();
  }

  @Test
  void aSecondApply_changesNothing_andTheReportHoldsNoGameText() {
    byte[] catalogue =
        P4kTestCatalogues.bytes(
            P4kStarmapFixtures.catalogue(
                P4kStarmapFixtures.object(SYSTEM, "SolarSystem", "Krt Stanton", null),
                P4kStarmapFixtures.object(PLANET, "Planet", "Krt Hurston", SYSTEM)));
    P4kImportResultDto first = runs.apply(catalogue, false);
    P4kImportResultDto second = runs.apply(catalogue, false);

    assertThat(second.starmapObjects()).isNotNull();
    assertThat(second.starmapObjects().enriched()).isZero();
    assertThat(second.starmapObjects().matched()).isEqualTo(2);
    assertThat(P4kImportRuns.report(changeRepository, first.runId()))
        .filteredOn(c ->
            c.getKind() == P4kKind.STARMAP_OBJECT
                && c.getGuid() != null
                && (c.getGuid().equals(PLANET) || c.getGuid().equals(SYSTEM)))
        .isNotEmpty()
        .allSatisfy(c -> assertThat(c.getNameEn()).isNull());
  }
}
