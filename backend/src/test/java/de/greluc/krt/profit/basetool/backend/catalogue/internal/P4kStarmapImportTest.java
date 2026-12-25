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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.assertj.core.groups.Tuple;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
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

  /** The columns whose value a cell of the object, its type or its placement states. */
  private static final List<String> STATED_COLUMNS =
      List.of(
          "type",
          "star_system",
          "hide_in_starmap",
          "position_x",
          "position_y",
          "position_z",
          "parent_id",
          "obstruction_radius",
          "arrival_radius",
          "adoption_radius",
          "quantum_destination",
          "ignored_as_obstacle",
          "block_travel",
          "nav_icon",
          "amenities",
          "affiliation",
          "jurisdiction",
          "body_radius");

  /** The columns of the name of a jurisdiction, which its own row states. */
  private static final List<String> JURISDICTION_NAMES =
      List.of("jurisdiction_name", "jurisdiction_name_de");

  private static final String JURISDICTIONS = "definitions.jurisdictions";

  /** The jurisdiction the catalogue names. */
  private static final String KRT_LAW = "jurisdictions/krt/krtlaw";

  @ParameterizedTest
  @CsvSource({"true,false,false", "false,true,false", "false,false,true"})
  void anApply_storesEachTravelFactInItsOwnColumn(
      boolean destination, boolean ignored, boolean blocked) {
    ObjectNode planet = P4kStarmapFixtures.object(PLANET, "KrtPlanet", "Krt Hurston", null);
    planet.put("blockTravel", blocked);
    planet
        .putObject("quantumTravelData")
        .put("obstructionRadius", 1009.5)
        .put("arrivalRadius", 22.5)
        .put("adoptionRadius", 333.5);
    ObjectNode root = P4kStarmapFixtures.catalogue(planet);
    P4kReducedRecords.row(root, P4kReducedRecords.STARMAP_TYPES, "name", "KrtPlanet")
        .put("validQuantumTravelDestination", destination)
        .put("ignoreAsRoutingObstacle", ignored);

    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(stored(PLANET))
        .extracting(
            StarmapObject::getObstructionRadius,
            StarmapObject::getArrivalRadius,
            StarmapObject::getAdoptionRadius,
            StarmapObject::getQuantumDestination,
            StarmapObject::getIgnoredAsObstacle,
            StarmapObject::getBlockTravel)
        .containsExactly(1009.5, 22.5, 333.5, destination, ignored, blocked);
  }

  @ParameterizedTest
  @ValueSource(strings = {"unreadable", "invalid", "unsupported"})
  void aFactTheCatalogueCannotRead_keepsTheStoredOne_losesItsAttestation_andIsReported(
      String state) {
    runs.apply(P4kTestCatalogues.bytes(systemAndPlanet()), false);
    List<Object> before = statedFacts();
    assertThat(before).doesNotContainNull();
    assertThat(stored(PLANET).getP4kValueOrigins().columns()).containsKeys(columns());

    UUID runId =
        runs.apply(P4kTestCatalogues.bytes(withEveryFactAs(systemAndPlanet(), state)), false)
            .runId();

    assertThat(statedFacts()).isEqualTo(before);
    assertThat(stored(PLANET).getP4kValueOrigins().columns()).doesNotContainKeys(columns());
    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change -> PLANET.equals(change.getGuid()))
        .extracting(
            P4kImportChange::getChangeType,
            P4kImportChange::getFieldName,
            P4kImportChange::getNewValue)
        .containsExactlyInAnyOrderElementsOf(
            STATED_COLUMNS.stream()
                .map(column -> tuple(P4kChangeType.UNKNOWN_VALUE, column, "unreadable"))
                .toList());
  }

  @ParameterizedTest
  @ValueSource(strings = {"absent", "null"})
  void aFactTheCatalogueLeavesOut_clearsTheStoredOne(String state) {
    runs.apply(P4kTestCatalogues.bytes(systemAndPlanet()), false);

    P4kImportResultDto result =
        runs.apply(P4kTestCatalogues.bytes(withEveryFactAs(systemAndPlanet(), state)), false);

    assertThat(statedFacts()).containsOnlyNulls();
    assertThat(result.starmapObjects().unknownValues()).isZero();
  }

  @Test
  void aNewObjectWithAFactTheCatalogueCannotRead_isReportedAsWell_inAPreviewToo() {
    byte[] catalogue = P4kTestCatalogues.bytes(withEveryFactAs(systemAndPlanet(), "unreadable"));

    assertThat(runs.preview(catalogue).starmapObjects().unknownValues())
        .isEqualTo(STATED_COLUMNS.size());
    assertThat(runs.apply(catalogue, false).starmapObjects().unknownValues())
        .isEqualTo(STATED_COLUMNS.size());
  }

  /**
   * Builds the catalogue of the star system and a planet that states every fact.
   *
   * @return the catalogue tree
   */
  @NotNull
  private static ObjectNode systemAndPlanet() {
    ObjectNode planet = profiled("Krt Clinic");
    planet.put("type", "KrtPlanet").put("parentGuid", SYSTEM.toString()).put("blockTravel", false);
    planet
        .putObject("quantumTravelData")
        .put("obstructionRadius", 1009.5)
        .put("arrivalRadius", 22.5)
        .put("adoptionRadius", 333.5);
    ObjectNode root =
        withAmenities(
            P4kStarmapFixtures.object(SYSTEM, "SolarSystem", "Krt Stanton", null), planet);
    P4kReducedRecords.row(root, P4kReducedRecords.STARMAP_TYPES, "name", "KrtPlanet")
        .put("validQuantumTravelDestination", true)
        .put("ignoreAsRoutingObstacle", false);
    return root;
  }

  /**
   * Gives every cell that states a fact of the planet a state without a value.
   *
   * @param root the catalogue tree
   * @param state the state
   * @return the tree
   */
  @NotNull
  private static ObjectNode withEveryFactAs(@NotNull ObjectNode root, @NotNull String state) {
    ObjectNode record =
        P4kReducedRecords.row(root, P4kReducedRecords.STARMAP_OBJECTS, "guid", PLANET.toString());
    List.of(
            "type",
            "parent",
            "hideInStarmap",
            "quantumTravelData",
            "blockTravel",
            "navIcon",
            "amenities",
            "affiliation",
            "jurisdiction")
        .forEach(field -> record.set(field, P4kCells.withState(state)));
    ObjectNode placement =
        P4kReducedRecords.row(
            root, P4kReducedRecords.STARMAP_PLACEMENTS, "objectGuid", PLANET.toString());
    List.of("system", "position", "planetRadius")
        .forEach(field -> placement.set(field, P4kCells.withState(state)));
    return root;
  }

  /**
   * Reads the planet's stored facts.
   *
   * @return the values in the order of {@link #STATED_COLUMNS}
   */
  @NotNull
  private List<Object> statedFacts() {
    StarmapObject planet = stored(PLANET);
    return Arrays.asList(
        planet.getType(),
        planet.getStarSystem(),
        planet.getHideInStarmap(),
        planet.getPositionX(),
        planet.getPositionY(),
        planet.getPositionZ(),
        planet.getParentId(),
        planet.getObstructionRadius(),
        planet.getArrivalRadius(),
        planet.getAdoptionRadius(),
        planet.getQuantumDestination(),
        planet.getIgnoredAsObstacle(),
        planet.getBlockTravel(),
        planet.getNavIcon(),
        planet.getAmenities(),
        planet.getAffiliation(),
        planet.getJurisdiction(),
        planet.getBodyRadius());
  }

  @NotNull
  private static String[] columns() {
    return STATED_COLUMNS.toArray(String[]::new);
  }

  @Test
  void anApply_storesTheQuantumTravelFacts_andALaterOneClearsWhatTheCatalogueNoLongerStates() {
    ObjectNode planet = P4kStarmapFixtures.object(PLANET, "Planet", "Krt Hurston", null);
    planet.put("blockTravel", false);
    planet
        .putObject("quantumTravelData")
        .put("obstructionRadius", 1009.5)
        .put("arrivalRadius", 0)
        .putNull("adoptionRadius");
    runs.apply(P4kTestCatalogues.bytes(P4kStarmapFixtures.catalogue(planet)), false);

    StarmapObject stored = stored(PLANET);
    assertThat(stored.getObstructionRadius()).isEqualTo(1009.5);
    assertThat(stored.getArrivalRadius()).isZero();
    assertThat(stored.getAdoptionRadius()).isNull();
    assertThat(stored.getBlockTravel()).isFalse();
    assertThat(stored.getP4kValueOrigins().originOf("arrival_radius", 0.0))
        .isEqualTo(P4kValueOrigin.ENCRYPTED);

    planet.set("quantumTravelData", P4kCells.withState("absent"));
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

    assertThat(stored(JUMP_POINT).getLargestShipSize()).hasToString("L");

    runs.apply(P4kTestCatalogues.bytes(P4kStarmapFixtures.catalogue(gate)), false);

    StarmapObject kept = stored(JUMP_POINT);
    assertThat(kept.getLargestShipSize()).hasToString("L");
    assertThat(kept.getP4kValueOrigins().columns()).doesNotContainKey("largest_ship_size");
  }

  @Test
  void aTunnelBelowEveryShip_isStoredAsASizeOfItsOwn_andReplacesALargerOne() {
    ObjectNode gate = P4kStarmapFixtures.object(JUMP_POINT, "JumpPoint", "Krt Pyro Gateway", null);
    runs.apply(P4kTestCatalogues.bytes(P4kStarmapFixtures.withGate(gate, "XL")), false);

    P4kImportResultDto result =
        runs.apply(P4kTestCatalogues.bytes(P4kStarmapFixtures.withGate(gate, "TINY")), false);

    assertThat(stored(JUMP_POINT).getLargestShipSize()).hasToString("TINY");
    assertThat(result.starmapObjects().unknownValues()).isZero();
  }

  @Test
  void anUnknownShipSize_isReportedOnce_andKeepsTheStoredOne() {
    ObjectNode gate = P4kStarmapFixtures.object(JUMP_POINT, "JumpPoint", "Krt Pyro Gateway", null);
    runs.apply(P4kTestCatalogues.bytes(P4kStarmapFixtures.withGate(gate, "L")), false);

    P4kImportResultDto result =
        runs.apply(P4kTestCatalogues.bytes(P4kStarmapFixtures.withGate(gate, "XXL")), false);

    assertThat(stored(JUMP_POINT).getLargestShipSize()).hasToString("L");
    assertThat(result.starmapObjects().unknownValues()).isEqualTo(1);
  }

  @Test
  void aGateWithAConfigurationTheCatalogueCannotRead_isNotReadCompletely() {
    ObjectNode gate = P4kStarmapFixtures.object(JUMP_POINT, "JumpPoint", "Krt Pyro Gateway", null);
    runs.apply(P4kTestCatalogues.bytes(P4kStarmapFixtures.withGate(gate, "L")), false);
    ObjectNode root = P4kStarmapFixtures.withGate(gate, "M");
    P4kStarmapFixtures.operateAlso(root, 1)
        .set("largestShipSizeCode", P4kCells.withState("unsupported"));

    P4kImportResultDto result = runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(stored(JUMP_POINT).getLargestShipSize()).hasToString("L");
    assertThat(result.starmapObjects().unknownValues()).isEqualTo(1);
  }

  @Test
  void aConfigurationOfAnotherOwnerAtTheSameIndex_isNotTheGates() {
    ObjectNode gate = P4kStarmapFixtures.object(JUMP_POINT, "JumpPoint", "Krt Pyro Gateway", null);
    runs.apply(P4kTestCatalogues.bytes(P4kStarmapFixtures.withGate(gate, "L")), false);
    ObjectNode root = P4kStarmapFixtures.withGate(gate, "M");
    P4kReducedRecords.row(
            root,
            P4kStarmapFixtures.JUMP_CONFIGURATIONS,
            "ownerGuid",
            P4kStarmapFixtures.GATE_OWNER_GUID)
        .put("ownerGuid", SYSTEM.toString());

    P4kImportResultDto result = runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(stored(JUMP_POINT).getLargestShipSize()).hasToString("L");
    assertThat(result.starmapObjects().unknownValues()).isEqualTo(1);
  }

  @Test
  void anApply_storesTheProfileOfAnObject_andAChangedOneIsAChangedRow() {
    ObjectNode planet = profiled("Krt Clinic", "Krt Garage");
    runs.apply(P4kTestCatalogues.bytes(withAmenities(planet)), false);

    StarmapObject stored = stored(PLANET);
    assertThat(stored.getNavIcon()).isEqualTo("Planet");
    assertThat(stored.getAmenities()).containsExactly("Krt Clinic", "Krt Garage");
    assertThat(stored.getAffiliation()).isEqualTo("headhunters");
    assertThat(stored.getJurisdiction()).isEqualTo("krtlaw");
    assertThat(stored.getJurisdictionName()).isEqualTo("Krt Law");
    assertThat(stored.getJurisdictionNameDe()).isEqualTo("Krt Recht");
    assertThat(stored.getP4kValueOrigins().columns())
        .containsKeys(JURISDICTION_NAMES.toArray(String[]::new));
    assertThat(stored.getBodyRadius()).isEqualTo(325000.0);
    assertThat(stored.getDescription()).isEqualTo("Krt lore");
    assertThat(stored.getDescriptionDe()).isEqualTo("Krt Lore (DE)");

    ObjectNode changed = profiled("Krt Garage", "Krt Clinic");
    changed.remove("jurisdiction");
    changed.put("navIcon", "LandingZone");
    ((ObjectNode) changed.get("description")).put("en", "Krt new lore");
    UUID runId = runs.apply(P4kTestCatalogues.bytes(withAmenities(changed)), false).runId();

    assertThat(stored(PLANET).getNavIcon()).isEqualTo("LandingZone");
    assertThat(stored(PLANET).getAmenities()).containsExactly("Krt Garage", "Krt Clinic");
    assertThat(stored(PLANET).getJurisdiction()).isNull();
    assertThat(stored(PLANET).getJurisdictionName()).isNull();
    assertThat(stored(PLANET).getJurisdictionNameDe()).isNull();
    assertThat(stored(PLANET).getDescription()).isEqualTo("Krt new lore");
    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change -> PLANET.equals(change.getGuid()))
        .extracting(
            P4kImportChange::getFieldName,
            P4kImportChange::getOldValue,
            P4kImportChange::getNewValue)
        .containsExactlyInAnyOrder(
            tuple("amenities", "Krt Clinic, Krt Garage", "Krt Garage, Krt Clinic"),
            tuple("nav_icon", "Planet", "LandingZone"),
            tuple("jurisdiction", "krtlaw", null),
            tuple("jurisdiction_name", "Krt Law", null),
            tuple("jurisdiction_name_de", "Krt Recht", null),
            tuple("description", null, null));
  }

  @Test
  void aPreview_reportsAChangedProfileAsTheApplyDoes() {
    runs.apply(P4kTestCatalogues.bytes(withAmenities(profiled("Krt Clinic"))), false);
    ObjectNode changed = profiled("Krt Garage");
    changed.put("navIcon", "LandingZone").remove("affiliation");
    jurisdiction(changed, "jurisdictions/krt/unnamed");
    byte[] catalogue = P4kTestCatalogues.bytes(withAmenities(changed));

    List<P4kImportChange> previewed = runs.previewWithReport(catalogue).changes();

    assertThat(stored(PLANET).getNavIcon()).isEqualTo("Planet");
    UUID runId = runs.apply(catalogue, false).runId();
    assertThat(planetRows(previewed))
        .isNotEmpty()
        .containsExactlyInAnyOrderElementsOf(
            planetRows(P4kImportRuns.report(changeRepository, runId)));
  }

  @Test
  void aNameTheCatalogueDoesNotGive_staysOnlyWhileTheObjectKeepsItsJurisdiction() {
    runs.apply(P4kTestCatalogues.bytes(withAmenities(profiled())), false);

    runs.apply(P4kTestCatalogues.bytes(P4kStarmapFixtures.catalogue(profiled())), false);

    assertThat(stored(PLANET).getJurisdictionName()).isEqualTo("Krt Law");
    assertThat(stored(PLANET).getJurisdictionNameDe()).isEqualTo("Krt Recht");
    assertThat(stored(PLANET).getP4kValueOrigins().columns())
        .doesNotContainKeys(JURISDICTION_NAMES.toArray(String[]::new));

    ObjectNode moved = profiled();
    jurisdiction(moved, "jurisdictions/krt/unnamed");
    runs.apply(P4kTestCatalogues.bytes(withAmenities(moved)), false);

    assertThat(stored(PLANET).getJurisdiction()).isEqualTo("unnamed");
    assertThat(stored(PLANET).getJurisdictionName()).isNull();
    assertThat(stored(PLANET).getJurisdictionNameDe()).isNull();
  }

  @Test
  void anUnreadableNameOfAnotherJurisdiction_clearsTheStoredOne_andIsReported_inAPreviewToo() {
    runs.apply(P4kTestCatalogues.bytes(withAmenities(profiled())), false);
    String unnamed = "jurisdictions/krt/unnamed";
    ObjectNode moved = profiled();
    jurisdiction(moved, unnamed);
    ObjectNode root = withAmenities(moved);
    P4kReducedRecords.rows(root, JURISDICTIONS)
        .addObject()
        .put("guid", guidOf(unnamed))
        .set("name", P4kCells.withState("unreadable"));
    byte[] catalogue = P4kTestCatalogues.bytes(root);

    List<P4kImportChange> previewed = runs.previewWithReport(catalogue).changes();
    UUID runId = runs.apply(catalogue, false).runId();

    assertThat(stored(PLANET).getJurisdictionName()).isNull();
    assertThat(stored(PLANET).getJurisdictionNameDe()).isNull();
    List<Tuple> expected =
        List.of(
            tuple(P4kChangeType.CHANGED, "jurisdiction", "krtlaw", "unnamed"),
            tuple(P4kChangeType.CHANGED, "jurisdiction_name", "Krt Law", null),
            tuple(P4kChangeType.CHANGED, "jurisdiction_name_de", "Krt Recht", null),
            tuple(P4kChangeType.UNKNOWN_VALUE, "jurisdiction_name", null, "unreadable"),
            tuple(P4kChangeType.UNKNOWN_VALUE, "jurisdiction_name_de", null, "unreadable"));
    assertThat(planetRows(P4kImportRuns.report(changeRepository, runId)))
        .containsExactlyInAnyOrderElementsOf(expected);
    assertThat(planetRows(previewed)).containsExactlyInAnyOrderElementsOf(expected);
  }

  @Test
  void aJurisdictionWithoutAGermanName_storesTheEnglishOneAlone() {
    runs.apply(P4kTestCatalogues.bytes(withAmenities(profiled())), false);
    ObjectNode root = withAmenities(profiled());
    P4kReducedRecords.row(root, JURISDICTIONS, "guid", guidOf(KRT_LAW))
        .put("name", P4kReducedRecords.text(root, "@krt_law_en", "Krt Law", null));

    UUID runId = runs.apply(P4kTestCatalogues.bytes(root), false).runId();

    assertThat(stored(PLANET).getJurisdictionName()).isEqualTo("Krt Law");
    assertThat(stored(PLANET).getJurisdictionNameDe()).isNull();
    assertThat(planetRows(P4kImportRuns.report(changeRepository, runId)))
        .containsExactly(tuple(P4kChangeType.CHANGED, "jurisdiction_name_de", "Krt Recht", null));
  }

  /**
   * Reads what a report says about the planet.
   *
   * @param changes the report rows of a preview or an APPLY
   * @return the type, column, old and new value of each row
   */
  @NotNull
  private static List<Tuple> planetRows(@NotNull List<P4kImportChange> changes) {
    return changes.stream()
        .filter(change -> PLANET.equals(change.getGuid()))
        .map(change ->
            tuple(
                change.getChangeType(),
                change.getFieldName(),
                change.getOldValue(),
                change.getNewValue()))
        .toList();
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
      links.addObject().put("guid", guidOf(amenity)).put("recordPath", "records/amenities");
    }
    planet
        .putObject("affiliation")
        .put("guid", SYSTEM.toString())
        .put("recordPath", "records/factions_legacy/headhunters");
    jurisdiction(planet, KRT_LAW);
    planet.put("planetRadius", 325000).put("navIcon", "Planet");
    planet
        .putObject("description")
        .put("key", "@krt_hurston_desc")
        .put("en", "Krt lore")
        .put("de", "Krt Lore (DE)");
    return planet;
  }

  /**
   * Links an object to a jurisdiction.
   *
   * @param object the object
   * @param path the path of the jurisdiction's record, which its GUID is derived from
   */
  private static void jurisdiction(@NotNull ObjectNode object, @NotNull String path) {
    object.putObject("jurisdiction").put("guid", guidOf(path)).put("recordPath", path);
  }

  /**
   * Builds the catalogue of some objects, the amenity types they link to and one jurisdiction.
   *
   * @param objects the objects
   * @return the catalogue tree
   */
  @NotNull
  private static ObjectNode withAmenities(@NotNull ObjectNode... objects) {
    ObjectNode root = P4kStarmapFixtures.catalogue(objects);
    ArrayNode types = P4kReducedRecords.rows(root, "definitions.starmapAmenities");
    for (String name : List.of("Krt Clinic", "Krt Garage")) {
      types.addObject().put("guid", guidOf(name)).put("name", name);
    }
    ((ObjectNode) P4kReducedRecords.catalog(root).get("definitions"))
        .putObject("jurisdictions")
        .put("availability", "available")
        .putArray("rows")
        .addObject()
        .put("guid", guidOf(KRT_LAW))
        .put("name", P4kReducedRecords.text(root, "@krt_law", "Krt Law", "Krt Recht"));
    return root;
  }

  @NotNull
  private static String guidOf(@NotNull String name) {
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
