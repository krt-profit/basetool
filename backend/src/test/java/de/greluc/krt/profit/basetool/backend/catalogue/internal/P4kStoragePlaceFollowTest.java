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

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDomain;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditEventDto;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditService;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectPair;
import de.greluc.krt.profit.basetool.backend.catalogue.api.City;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CityRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SpaceStation;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SpaceStationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.identity.api.ApprovalStatus;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ObjectNode;

/**
 * A storage place whose object left the game follows its city or space station to the only new
 * object it matches and keeps its id; several matches or a missing one go to review (REQ-P4K-116).
 */
@SpringBootTest
@Transactional
class P4kStoragePlaceFollowTest {

  private static final UUID SYSTEM = UUID.fromString("5a000000-0000-4000-8000-000000000031");
  private static final UUID HURSTON = UUID.fromString("5a000000-0000-4000-8000-000000000032");
  private static final UUID OLD = UUID.fromString("5a000000-0000-4000-8000-000000000033");
  private static final UUID NEXT = UUID.fromString("5a000000-0000-4000-8000-000000000034");
  private static final UUID TWIN = UUID.fromString("5a000000-0000-4000-8000-000000000035");
  private static final UUID DISTRICT = UUID.fromString("5a000000-0000-4000-8000-000000000036");

  /** The name of the test city in UEX and in the game. */
  private static final String LORVILLE = "Krt Lorville";

  /** The curated name of the storage place, which no import writes. */
  private static final String DEPOT = "Krt Lorville Depot";

  /** The dataset of the storage registrations. */
  private static final String INVENTORIES = "placements.locationInventories";

  /** Enough objects for one vanished object to stay below the mass guard. */
  private static final int FILLERS = 40;

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private P4kReviewCaseRepository caseRepository;
  @Autowired private StarmapObjectRepository objectRepository;
  @Autowired private StarmapObjectRedirectRepository redirectRepository;
  @Autowired private StarSystemRepository starSystemRepository;
  @Autowired private PlanetRepository planetRepository;
  @Autowired private CityRepository cityRepository;
  @Autowired private SpaceStationRepository stationRepository;
  @Autowired private LocationRepository locationRepository;
  @Autowired private StarmapPlaceRows placeRows;
  @Autowired private StarmapAdminService adminService;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private UserRepository userRepository;
  @Autowired private AuditService auditService;
  @Autowired private JdbcTemplate jdbc;

  private final List<UUID> caseGuids = new ArrayList<>(List.of(OLD, NEXT, TWIN));

  private P4kImportRuns runs;
  private City city;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
    P4kStarmapFixtures fixtures =
        new P4kStarmapFixtures(starSystemRepository, planetRepository, cityRepository);
    fixtures.starSystem(P4kStarmapFixtures.SYSTEM, true);
    fixtures.planet("Krt Hurston", P4kStarmapFixtures.SYSTEM);
    city = fixtures.city(LORVILLE, P4kStarmapFixtures.SYSTEM, "Krt Hurston");
    caseGuids.add(P4kStarmapLinker.caseGuid(StarmapPlaceKind.CITY, city.getId()));
    runs.apply(tree(lorville(OLD)), false, true);
  }

  @Test
  void aCityThatReturnsUnderANewGuid_keepsItsPlaceUnderItsId() {
    UUID placeId = placeOnCity();
    jdbc.update("UPDATE starmap_object SET visibility_override = 'VISIBLE' WHERE id = ?", placeId);

    runs.apply(tree(lorville(NEXT), child(DISTRICT, NEXT)), false);

    StarmapObject object = objectRepository.findById(placeId).orElseThrow();
    assertThat(object.getP4kUuid()).isEqualTo(NEXT);
    assertThat(object.getP4kDeletedAt()).isNull();
    assertThat(object.getVisibilityOverride()).isEqualTo(StarmapVisibilityOverride.VISIBLE);
    assertThat(objectRepository.findByP4kUuid(OLD)).isEmpty();
    assertThat(objectRepository.findByP4kUuid(DISTRICT).orElseThrow().getParentId())
        .isEqualTo(placeId);
    assertThat(linkOf(StarmapPlaceKind.CITY, city.getId())).isEqualTo(placeId);
    assertThat(locationRepository.findById(placeId))
        .get()
        .extracting(Location::getName)
        .isEqualTo(DEPOT);
    assertThat(cases()).isEmpty();
  }

  @Test
  void theAbsorbedObject_redirectsToThePlace() {
    UUID placeId = placeOnCity();
    runs.apply(partialTree(lorville(NEXT)), false);
    UUID absorbed = objectRepository.findByP4kUuid(NEXT).orElseThrow().getId();
    assertThat(absorbed).isNotEqualTo(placeId);

    runs.apply(tree(lorville(NEXT)), false);

    assertThat(redirectRepository.findPairs())
        .contains(new CatalogueRedirectPair(absorbed, placeId));
    assertThat(jdbc.queryForList("SELECT 1 FROM starmap_object WHERE id = ?", absorbed)).isEmpty();
  }

  @Test
  void aSecondApplyOfTheSameCatalogue_changesNothingMore() {
    placeOnCity();
    runs.apply(tree(lorville(NEXT), child(DISTRICT, NEXT)), false);

    P4kImportResultDto again = runs.apply(tree(lorville(NEXT), child(DISTRICT, NEXT)), false);

    assertThat(P4kImportRuns.report(changeRepository, again.runId()))
        .filteredOn(change -> change.getKind() == P4kKind.STARMAP_OBJECT)
        .filteredOn(change -> change.getChangeType() == P4kChangeType.CHANGED)
        .isEmpty();
    assertThat(moves()).hasSize(1);
  }

  @Test
  void theMove_isReportedOnce_andAudited_andIsNoVanishedObject() {
    UUID placeId = placeOnCity();

    UUID runId = runs.apply(tree(lorville(NEXT)), false).runId();

    List<P4kImportChange> report =
        P4kImportRuns.report(changeRepository, runId).stream()
            .filter(change -> change.getKind() == P4kKind.STARMAP_OBJECT)
            .toList();
    assertThat(report)
        .filteredOn(change -> P4kReportColumns.P4K_UUID.equals(change.getFieldName()))
        .singleElement()
        .satisfies(change -> {
          assertThat(change.getChangeType()).isEqualTo(P4kChangeType.CHANGED);
          assertThat(change.getOldValue()).isEqualTo(OLD.toString());
          assertThat(change.getNewValue()).isEqualTo(NEXT.toString());
          assertThat(change.getNameEn()).isEqualTo(DEPOT);
        });
    assertThat(report)
        .extracting(P4kImportChange::getChangeType)
        .doesNotContain(P4kChangeType.VANISHED);
    assertThat(moves())
        .singleElement()
        .satisfies(event -> {
          assertThat(event.subjectId()).isEqualTo(placeId);
          assertThat(event.details()).contains("guid=" + NEXT).contains("previousGuid=" + OLD);
        });
  }

  @Test
  void theMove_announcesTheEntriesAtThePlace() {
    UUID placeId = placeOnCity();
    UUID ship = ship(placeId);
    jdbc.update("DELETE FROM exchange_change WHERE tx = (pg_current_xact_id()::text)::bigint");

    runs.apply(tree(lorville(NEXT)), false);

    assertThat(
            jdbc.queryForList(
                "SELECT entity_key FROM exchange_change"
                    + " WHERE tx = (pg_current_xact_id()::text)::bigint AND resource = 'SHIP'",
                String.class))
        .containsExactly(ship.toString());
    assertThat(jdbc.queryForObject("SELECT location_id FROM ship WHERE id = ?", UUID.class, ship))
        .isEqualTo(placeId);
  }

  @Test
  void aPreview_reportsTheMove_andChangesNothing() {
    UUID placeId = placeOnCity();

    List<P4kImportChange> report = runs.previewWithReport(tree(lorville(NEXT))).changes();

    assertThat(report)
        .filteredOn(change -> change.getKind() == P4kKind.STARMAP_OBJECT)
        .filteredOn(change -> P4kReportColumns.P4K_UUID.equals(change.getFieldName()))
        .hasSize(1);
    assertThat(report)
        .filteredOn(change -> change.getKind() == P4kKind.STARMAP_OBJECT)
        .extracting(P4kImportChange::getChangeType)
        .doesNotContain(P4kChangeType.VANISHED);
    assertThat(objectRepository.findById(placeId).orElseThrow().getP4kUuid()).isEqualTo(OLD);
    assertThat(moves()).isEmpty();
  }

  @Test
  void twoPossibleSuccessors_moveNothing_andOpenOneCase_untilOneIsLeft() {
    UUID placeId = placeOnCity();

    runs.apply(tree(lorville(NEXT), lorville(TWIN)), false);

    StarmapObject object = objectRepository.findById(placeId).orElseThrow();
    assertThat(object.getP4kUuid()).isEqualTo(OLD);
    assertThat(object.getP4kDeletedAt()).isNotNull();
    assertThat(linkOf(StarmapPlaceKind.CITY, city.getId())).isEqualTo(placeId);
    assertThat(cases())
        .singleElement()
        .satisfies(c -> {
          assertThat(c.getReason()).isEqualTo(P4kReviewReason.STARMAP_LINK_PROTECTED);
          assertThat(c.getGuid())
              .isEqualTo(P4kStarmapLinker.caseGuid(StarmapPlaceKind.CITY, city.getId()));
        });

    runs.apply(tree(lorville(NEXT)), false);

    assertThat(objectRepository.findById(placeId).orElseThrow().getP4kUuid()).isEqualTo(NEXT);
    assertThat(cases()).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"type", "parent", "position"})
  void aNamesakeTheCatalogueCannotReadFully_movesNothing_andOpensOneCase(String field) {
    UUID placeId = placeOnCity();
    ObjectNode root = nodes(lorville(NEXT), lorville(TWIN));
    boolean placed = "position".equals(field);
    P4kReducedRecords.row(
            root,
            placed ? P4kReducedRecords.STARMAP_PLACEMENTS : P4kReducedRecords.STARMAP_OBJECTS,
            placed ? "objectGuid" : "guid",
            TWIN.toString())
        .set(field, P4kCells.withState("unreadable"));

    runs.apply(
        P4kTestCatalogues.bytes(P4kTestCatalogues.withSelection(root, INVENTORIES, "explicit")),
        false);

    assertThat(objectRepository.findById(placeId).orElseThrow().getP4kUuid()).isEqualTo(OLD);
    assertThat(moves()).isEmpty();
    assertThat(cases())
        .singleElement()
        .extracting(P4kReviewCase::getReason)
        .isEqualTo(P4kReviewReason.STARMAP_LINK_PROTECTED);
  }

  @Test
  void aCityWithoutASuccessor_opensTheStorageCaseOnly() {
    UUID placeId = placeOnCity();

    runs.apply(tree(), false);

    assertThat(linkOf(StarmapPlaceKind.CITY, city.getId())).isEqualTo(placeId);
    assertThat(cases())
        .singleElement()
        .satisfies(c -> {
          assertThat(c.getReason()).isEqualTo(P4kReviewReason.STORAGE_REGISTRATION_GONE);
          assertThat(c.getGuid()).isEqualTo(OLD);
          assertThat(c.getRowId()).isEqualTo(placeId);
        });
  }

  @Test
  void aPlaceThatMoved_isCheckedAgainstTheStorageOfItsNewObject() {
    UUID placeId = placeOnCity();

    runs.apply(P4kTestCatalogues.bytes(nodes(lorville(NEXT))), false);

    assertThat(objectRepository.findById(placeId).orElseThrow().getP4kUuid()).isEqualTo(NEXT);
    assertThat(cases())
        .singleElement()
        .satisfies(c -> {
          assertThat(c.getReason()).isEqualTo(P4kReviewReason.STORAGE_REGISTRATION_GONE);
          assertThat(c.getGuid()).isEqualTo(NEXT);
          assertThat(c.getRowId()).isEqualTo(placeId);
        });
  }

  @Test
  void aCityTheImportLinksAfterItsPlaceExists_becomesThePlacesCity_andIsReported() {
    UUID placeId = place(null, null);
    jdbc.update("UPDATE city SET starmap_object_id = NULL WHERE id = ?", city.getId());

    List<P4kImportChange> preview = runs.previewWithReport(tree(lorville(OLD))).changes();

    assertThat(newCities(preview)).containsExactly(LORVILLE);
    assertThat(locationRepository.findById(placeId).orElseThrow().getCity()).isNull();

    UUID runId = runs.apply(tree(lorville(OLD)), false).runId();

    assertThat(newCities(P4kImportRuns.report(changeRepository, runId))).containsExactly(LORVILLE);
    assertThat(locationRepository.findById(placeId).orElseThrow().getCity()).isEqualTo(city);
    UUID again = runs.apply(tree(lorville(OLD)), false).runId();
    assertThat(newCities(P4kImportRuns.report(changeRepository, again))).isEmpty();
  }

  @Test
  void aStationLinkedToTheNewObjectOfAPlace_becomesItsStation() {
    UUID placeId = placeOnCity();
    SpaceStation station = new SpaceStation();
    station.setName("Krt Lorville Gate");
    station.setIsAvailableLive(true);
    stationRepository.saveAndFlush(station);
    runs.apply(partialTree(lorville(NEXT)), false);
    StarmapObject successor = objectRepository.findByP4kUuid(NEXT).orElseThrow();
    adminService.changeLink(
        new StarmapLinkChange(
            StarmapPlaceKind.SPACE_STATION,
            station.getId(),
            StarmapLinkAction.SET,
            P4kStarmapFixtures.seen(successor),
            null,
            false,
            null,
            false));

    runs.apply(tree(lorville(NEXT)), false);

    Location place = locationRepository.findById(placeId).orElseThrow();
    assertThat(objectRepository.findById(placeId).orElseThrow().getP4kUuid()).isEqualTo(NEXT);
    assertThat(place.getCity()).isEqualTo(city);
    assertThat(place.getSpaceStation()).isEqualTo(station);
  }

  @Test
  void aPlaceWithoutACityOrStation_movesNowhere_andOpensOneCase() {
    UUID placeId = place(null, null);

    runs.apply(tree(lorville(NEXT)), false);

    assertThat(objectRepository.findById(placeId).orElseThrow().getP4kUuid()).isEqualTo(OLD);
    assertThat(objectRepository.findByP4kUuid(NEXT)).isPresent();
    assertThat(cases())
        .singleElement()
        .extracting(P4kReviewCase::getReason)
        .isEqualTo(P4kReviewReason.STORAGE_REGISTRATION_GONE);
  }

  @Test
  void aPartialCatalogue_movesNothing_andOpensNoCase() {
    UUID placeId = placeOnCity();

    runs.apply(partialTree(lorville(NEXT)), false);

    StarmapObject object = objectRepository.findById(placeId).orElseThrow();
    assertThat(object.getP4kUuid()).isEqualTo(OLD);
    assertThat(object.getP4kDeletedAt()).isNull();
    assertThat(moves()).isEmpty();
    assertThat(cases())
        .extracting(P4kReviewCase::getReason)
        .doesNotContain(P4kReviewReason.STORAGE_REGISTRATION_GONE);
  }

  @Test
  void anObjectWithoutAReadableGuid_movesNothing_andOpensNoStorageCase() {
    UUID placeId = placeOnCity();
    ObjectNode root = nodes(lorville(NEXT), child(DISTRICT, NEXT));
    P4kReducedRecords.row(root, P4kReducedRecords.STARMAP_OBJECTS, "guid", DISTRICT.toString())
        .set("guid", P4kCells.withState("unreadable"));

    runs.apply(P4kTestCatalogues.bytes(root), false);

    StarmapObject object = objectRepository.findById(placeId).orElseThrow();
    assertThat(object.getP4kUuid()).isEqualTo(OLD);
    assertThat(object.getP4kDeletedAt()).isNull();
    assertThat(moves()).isEmpty();
    assertThat(cases())
        .extracting(P4kReviewCase::getReason)
        .doesNotContain(P4kReviewReason.STORAGE_REGISTRATION_GONE);
  }

  @Test
  void theMassGuard_holdsTheMoveBack_untilTheAdminOverridesIt() {
    UUID placeId = placeOnCity();
    byte[] shrunk =
        P4kTestCatalogues.bytes(P4kStarmapFixtures.catalogue(system(), hurston(), lorville(NEXT)));

    runs.apply(shrunk, false);
    assertThat(objectRepository.findById(placeId).orElseThrow().getP4kUuid()).isEqualTo(OLD);

    runs.apply(shrunk, false, true);
    assertThat(objectRepository.findById(placeId).orElseThrow().getP4kUuid()).isEqualTo(NEXT);
  }

  @Test
  void aCityAnAdminLinked_keepsItsPlacesObject() {
    UUID placeId = placeOnCity();
    adminService.changeLink(
        new StarmapLinkChange(
            StarmapPlaceKind.CITY,
            city.getId(),
            StarmapLinkAction.SET,
            new SeenStarmapObject(placeId, OLD),
            null,
            false,
            placeId,
            false));

    runs.apply(tree(lorville(NEXT)), false);

    assertThat(objectRepository.findById(placeId).orElseThrow().getP4kUuid()).isEqualTo(OLD);
    assertThat(moves()).isEmpty();
    assertThat(cases())
        .singleElement()
        .extracting(P4kReviewCase::getReason)
        .isEqualTo(P4kReviewReason.STORAGE_REGISTRATION_GONE);
  }

  @Test
  void aSuccessorThatCarriesAPlace_isLeftAlone_andOpensTheLinkCase() {
    UUID placeId = placeOnCity();
    runs.apply(partialTree(lorville(NEXT)), false);
    UUID taken = objectRepository.findByP4kUuid(NEXT).orElseThrow().getId();
    storagePlace(taken, "Krt Second Depot", null, null);

    runs.apply(tree(lorville(NEXT)), false);

    assertThat(objectRepository.findById(placeId).orElseThrow().getP4kUuid()).isEqualTo(OLD);
    assertThat(objectRepository.findById(taken).orElseThrow().getP4kUuid()).isEqualTo(NEXT);
    assertThat(cases())
        .singleElement()
        .extracting(P4kReviewCase::getReason)
        .isEqualTo(P4kReviewReason.STARMAP_LINK_PROTECTED);
  }

  @Test
  void aCityAndAStationThatMatchDifferentObjects_moveNothing_andOpenOneCase() {
    SpaceStation station = new SpaceStation();
    station.setName("Krt Lorville Gate");
    station.setStarSystemName(P4kStarmapFixtures.SYSTEM);
    station.setPlanetName("Krt Hurston");
    station.setIsAvailableLive(true);
    stationRepository.saveAndFlush(station);
    caseGuids.add(P4kStarmapLinker.caseGuid(StarmapPlaceKind.SPACE_STATION, station.getId()));
    UUID placeId = place(city, station);

    runs.apply(
        tree(
            lorville(NEXT),
            P4kStarmapFixtures.object(TWIN, "Manmade", "Krt Lorville Gate", HURSTON)),
        false);

    assertThat(objectRepository.findById(placeId).orElseThrow().getP4kUuid()).isEqualTo(OLD);
    assertThat(moves()).isEmpty();
    assertThat(cases())
        .singleElement()
        .satisfies(c -> {
          assertThat(c.getReason()).isEqualTo(P4kReviewReason.STARMAP_LINK_PROTECTED);
          assertThat(c.getGuid())
              .isEqualTo(P4kStarmapLinker.caseGuid(StarmapPlaceKind.CITY, city.getId()));
        });
  }

  /**
   * Builds a complete catalogue of the test star system that does not state the storage
   * registrations.
   *
   * @param objects the objects beside the system, the planet and the fillers
   * @return the plain catalogue JSON
   */
  private static byte @NotNull [] tree(@NotNull ObjectNode... objects) {
    return P4kTestCatalogues.bytes(
        P4kTestCatalogues.withSelection(nodes(objects), INVENTORIES, "explicit"));
  }

  /**
   * Builds the catalogue of {@link #tree} from a run that selected its starmap objects.
   *
   * @param objects the objects beside the system, the planet and the fillers
   * @return the plain catalogue JSON
   */
  private static byte @NotNull [] partialTree(@NotNull ObjectNode... objects) {
    return P4kTestCatalogues.bytes(
        P4kTestCatalogues.withSelection(
            P4kTestCatalogues.withSelection(nodes(objects), INVENTORIES, "explicit"),
            P4kReducedRecords.STARMAP_OBJECTS,
            "explicit"));
  }

  @NotNull
  private static ObjectNode nodes(@NotNull ObjectNode... objects) {
    List<ObjectNode> all = new ArrayList<>(List.of(system(), hurston()));
    IntStream.range(0, FILLERS)
        .mapToObj(i ->
            P4kStarmapFixtures.object(
                UUID.nameUUIDFromBytes(("follow-filler-" + i).getBytes()),
                "Outpost",
                "Krt Filler " + i,
                HURSTON))
        .forEach(all::add);
    all.addAll(Arrays.asList(objects));
    return P4kStarmapFixtures.catalogue(all.toArray(ObjectNode[]::new));
  }

  @NotNull
  private static ObjectNode system() {
    return P4kStarmapFixtures.object(SYSTEM, "SolarSystem", P4kStarmapFixtures.SYSTEM, null);
  }

  @NotNull
  private static ObjectNode hurston() {
    return P4kStarmapFixtures.object(HURSTON, "Planet", "Krt Hurston", SYSTEM);
  }

  @NotNull
  private static ObjectNode lorville(@NotNull UUID guid) {
    return P4kStarmapFixtures.object(guid, "LandingZone", LORVILLE, HURSTON);
  }

  @NotNull
  private static ObjectNode child(@NotNull UUID guid, @NotNull UUID parent) {
    return P4kStarmapFixtures.object(guid, "Outpost", "Krt Lorville District", parent);
  }

    assertThat(events(CatalogueAuditEventType.CATALOGUE_P4K_MASS_GUARD_OVERRIDDEN))
        .filteredOn(event -> runId.equals(event.subjectId()))
        .filteredOn(event -> event.details().contains("kind=STARMAP_OBJECT"))
        .singleElement()
        .satisfies(
            event -> assertThat(event.details()).contains("count=" + shown).contains("moved=1"));
  /**
   * Stores the storage place of the test city.
   *
   * @return the place's id
   */
  @NotNull
  private UUID placeOnCity() {
    return place(city, null);
  }

  /**
   * Stores a storage place on the city's first object.
   *
   * @param onCity the place's city, or {@code null}
   * @param onStation the place's space station, or {@code null}
   * @return the place's id
   */
  @NotNull
  private UUID place(@Nullable City onCity, @Nullable SpaceStation onStation) {
    UUID id = objectRepository.findByP4kUuid(OLD).orElseThrow().getId();
    storagePlace(id, DEPOT, onCity, onStation);
    return id;
  }

  private void storagePlace(
      @NotNull UUID objectId,
      @NotNull String name,
      @Nullable City onCity,
      @Nullable SpaceStation onStation) {
    Location place = new Location();
    place.setId(objectId);
    place.setName(name);
    place.setCity(onCity);
    place.setSpaceStation(onStation);
    locationRepository.saveAndFlush(place);
  }

  /**
   * Stores a ship of a member of its own at a place.
   *
   * @param placeId the place
   * @return the ship's id
   */
  @NotNull
  private UUID ship(@NotNull UUID placeId) {
    ShipType type = new ShipType();
    type.setName("follow-type-" + UUID.randomUUID());
    User owner = new User();
    owner.setId(UUID.randomUUID());
    owner.setUsername("follow-" + UUID.randomUUID());
    owner.setApprovalStatus(ApprovalStatus.ACTIVE);
    UUID ship = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO ship (id, name, ship_type_id, owner_id, location_id) VALUES (?, 'S', ?, ?, ?)",
        ship,
        shipTypeRepository.saveAndFlush(type).getId(),
        userRepository.saveAndFlush(owner).getId(),
        placeId);
    return ship;
  }

  /**
   * Lists the cities a report gives to storage places.
   *
   * @param report the report
   * @return the cities' names
   */
  @NotNull
  private static List<String> newCities(@NotNull List<P4kImportChange> report) {
    return report.stream()
        .filter(change -> change.getChangeType() == P4kChangeType.CHANGED)
        .filter(change -> "location.city_id".equals(change.getFieldName()))
        .map(P4kImportChange::getNewValue)
        .toList();
  }

  private UUID linkOf(StarmapPlaceKind kind, UUID rowId) {
    return placeRows.row(kind, rowId).orElseThrow().starmapObjectId();
  }

  /**
   * Lists the open review cases about the test's place and the rows it belongs to.
   *
   * @return the cases of the linker and of the storage review
   */
  @NotNull
  private List<P4kReviewCase> cases() {
    return caseRepository
        .findByKindAndReasonIn(
            P4kKind.STARMAP_OBJECT,
            List.of(
                P4kReviewReason.STARMAP_LINK_PROTECTED,
                P4kReviewReason.STARMAP_LINK_AMBIGUOUS,
                P4kReviewReason.STORAGE_REGISTRATION_GONE))
        .stream()
        .filter(c -> c.getStatus() == P4kReviewStatus.OPEN)
        .filter(c -> caseGuids.contains(c.getGuid()))
        .toList();
  }

  @NotNull
  private List<AuditEventDto> moves() {
    return auditService
        .getEvents(
            AuditDomain.CATALOGUE,
            null,
            null,
            null,
            CatalogueAuditEventType.CATALOGUE_STORAGE_PLACE_GUID_MOVED,
            null,
            PageRequest.of(0, 50))
        .getContent();
  }
}
    return events(CatalogueAuditEventType.CATALOGUE_STORAGE_PLACE_GUID_MOVED);
  }

  @NotNull
  private List<AuditEventDto> events(@NotNull CatalogueAuditEventType type) {
