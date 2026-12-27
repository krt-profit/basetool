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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.awaitility.Awaitility.await;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDomain;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditEventDto;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditService;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.City;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CityRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpTunnelSize;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SpaceStation;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SpaceStationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.events.TravelDataChangedEvent;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.identity.api.ApprovalStatus;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Transactional;

/**
 * An admin moves a storage place to another starmap object by relinking its station: the place
 * keeps its id and its stock, and every other reference follows the GUID it named (REQ-P4K-117).
 */
@SpringBootTest
@Transactional
@RecordApplicationEvents
class StoragePlaceRelinkTest {

  private static final UUID ADMIN = UUID.fromString("00000000-0000-0000-0000-00000000a4d1");

  /** The curated name of the storage place. */
  private static final String DEPOT = "Krt Relink Depot";

  /** The UEX id of the test station, which its reference on the exchange carries. */
  private static final int GATE_UEX_ID = 990_117;

  @Autowired private StarmapAdminService adminService;
  @Autowired private P4kReviewWorkspaceService workspaceService;
  @Autowired private P4kReviewCaseRepository caseRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private SyncCoordinator syncCoordinator;
  @Autowired private StarmapObjectRepository objectRepository;
  @Autowired private StarSystemRepository starSystemRepository;
  @Autowired private PlanetRepository planetRepository;
  @Autowired private CityRepository cityRepository;
  @Autowired private SpaceStationRepository stationRepository;
  @Autowired private LocationRepository locationRepository;
  @Autowired private StarmapPlaceRows placeRows;
  @Autowired private UexStoragePlaceRows placeStations;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private UserRepository userRepository;
  @Autowired private AuditService auditService;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ApplicationEvents events;

  private P4kStarmapFixtures fixtures;
  private StarmapObject planet;
  private UUID guidA;
  private UUID guidB;
  private UUID placeId;
  private UUID targetId;
  private City city;

  @BeforeEach
  void setUp() {
    fixtures = new P4kStarmapFixtures(starSystemRepository, planetRepository, cityRepository);
    fixtures.starSystem(P4kStarmapFixtures.SYSTEM, true);
    planet = object("Krt Hurston", "Planet", null);
    StarmapObject a = object("Krt Lorville", "LandingZone", planet.getId());
    StarmapObject b = object("Krt Lorville", "LandingZone", planet.getId());
    guidA = a.getP4kUuid();
    guidB = b.getP4kUuid();
    placeId = a.getId();
    targetId = b.getId();
    UUID uexPlanet = fixtures.planet("Krt Hurston", P4kStarmapFixtures.SYSTEM).getId();
    city = fixtures.city("Krt Lorville", P4kStarmapFixtures.SYSTEM, "Krt Hurston");
    link(StarmapPlaceKind.PLANET, uexPlanet, planet.getId());
    link(StarmapPlaceKind.CITY, city.getId(), placeId);
    storagePlace(placeId, DEPOT, city, null);
  }

  @Test
  void thePlace_keepsItsIdAndStock_andStandsForTheOtherObject() {
    UUID ship = ship();

    StarmapPlaceLinkDto row = relink();

    assertThat(guidOf(placeId)).isEqualTo(guidB);
    assertThat(guidOf(targetId)).isEqualTo(guidA);
    assertThat(jdbc.queryForObject("SELECT location_id FROM ship WHERE id = ?", UUID.class, ship))
        .isEqualTo(placeId);
    assertThat(locationRepository.existsById(targetId)).isFalse();
    assertThat(locationRepository.findById(placeId))
        .get()
        .satisfies(place -> {
          assertThat(place.getName()).isEqualTo(DEPOT);
          assertThat(place.getCity()).isEqualTo(city);
        });
    assertThat(row.starmapObjectId()).isEqualTo(placeId);
    assertThat(row.starmapObjectGuid()).isEqualTo(guidB);
    assertThat(row.manual()).isTrue();
    assertThat(row.storagePlaceId()).isEqualTo(placeId);
    assertThat(row.storagePlaceName()).isEqualTo(DEPOT);
  }

  @Test
  void theMove_isAnnouncedToTheTravelGeometry() {
    relink();

    assertThat(events.stream(TravelDataChangedEvent.class)).hasSize(1);
  }

  @Test
  void everyOtherReference_followsItsGuid_andTheAdminsVisibilityToo() {
    UUID terminalAtA = terminal(placeId);
    UUID terminalAtB = terminal(targetId);
    final StarmapObject childOfA = object("Krt District", "Outpost", placeId);
    jdbc.update("UPDATE starmap_object SET parent_id = ? WHERE id = ?", placeId, targetId);
    jdbc.update("UPDATE starmap_object SET visibility_override = 'HIDDEN' WHERE id = ?", targetId);

    relink();

    assertThat(guidOf(linkOf(StarmapPlaceKind.TERMINAL, terminalAtA))).isEqualTo(guidA);
    assertThat(guidOf(linkOf(StarmapPlaceKind.TERMINAL, terminalAtB))).isEqualTo(guidB);
    assertThat(objectRepository.findById(childOfA.getId()).orElseThrow().getParentId())
        .isEqualTo(targetId);
    assertThat(objectRepository.findById(placeId).orElseThrow())
        .satisfies(moved -> {
          assertThat(moved.getParentId()).isEqualTo(targetId);
          assertThat(moved.getVisibilityOverride()).isEqualTo(StarmapVisibilityOverride.HIDDEN);
        });
    assertThat(objectRepository.findById(targetId).orElseThrow().getVisibilityOverride()).isNull();
  }

  @Test
  void theDangerReportsOfAnObject_followItsGuid_evenWhenOneMemberRatedBothOnOneDay() {
    UUID member = member();
    danger(member, placeId, 5, "2954-06-14T10:00:00Z");
    danger(member, targetId, 1, "2954-06-14T11:00:00Z");
    danger(member(), placeId, 4, "2954-06-15T10:00:00Z");

    relink();

    assertThat(dangersOf(targetId)).containsExactly(5, 4);
    assertThat(dangersOf(placeId)).containsExactly(1);
  }

  @Test
  void theFirstListingOfAnObject_followsItsGuid() {
    Instant listed = Instant.parse("2954-01-02T03:04:05Z");
    jdbc.update(
        "UPDATE starmap_object SET created_at = ? WHERE id = ?", Timestamp.from(listed), targetId);

    relink();

    assertThat(objectRepository.findById(placeId).orElseThrow().getCreatedAt()).isEqualTo(listed);
    assertThat(objectRepository.findById(targetId).orElseThrow().getCreatedAt()).isBefore(listed);
  }

  @Test
  void theFactsAndTheDismissalOfAnObject_followItsGuid() {
    StarmapObject facts = objectRepository.findById(targetId).orElseThrow();
    facts.setAmenities(List.of("Refinery"));
    facts.setDescription("Krt description");
    facts.setLargestShipSize(JumpTunnelSize.L);
    facts.setBodyRadius(1000.0);
    objectRepository.saveAndFlush(facts);
    jdbc.update(
        "INSERT INTO starmap_storage_proposal_dismissal (starmap_object_id) VALUES (?)", targetId);

    relink();

    assertThat(objectRepository.findById(placeId).orElseThrow())
        .satisfies(moved -> {
          assertThat(moved.getAmenities()).containsExactly("Refinery");
          assertThat(moved.getDescription()).isEqualTo("Krt description");
          assertThat(moved.getLargestShipSize()).isEqualTo(JumpTunnelSize.L);
          assertThat(moved.getBodyRadius()).isEqualTo(1000.0);
        });
    assertThat(objectRepository.findById(targetId).orElseThrow())
        .satisfies(left -> {
          assertThat(left.getAmenities()).isNull();
          assertThat(left.getDescription()).isNull();
          assertThat(left.getLargestShipSize()).isNull();
          assertThat(left.getBodyRadius()).isNull();
        });
    assertThat(
            jdbc.queryForList(
                "SELECT starmap_object_id FROM starmap_storage_proposal_dismissal"
                    + " WHERE starmap_object_id IN (?, ?)",
                UUID.class,
                placeId,
                targetId))
        .containsExactly(placeId);
  }

  @Test
  void theMove_isOneAuditEvent_andAnnouncesTheEntriesAtThePlace() {
    UUID ship = ship();
    jdbc.update("DELETE FROM exchange_change WHERE tx = (pg_current_xact_id()::text)::bigint");

    relink();

    assertThat(events(CatalogueAuditEventType.CATALOGUE_STORAGE_PLACE_RELINKED))
        .singleElement()
        .satisfies(event -> {
          assertThat(event.subjectId()).isEqualTo(placeId);
          assertThat(event.details()).contains("guid=" + guidB).contains("previousGuid=" + guidA);
        });
    assertThat(events(CatalogueAuditEventType.CATALOGUE_STARMAP_LINK_SET))
        .extracting(AuditEventDto::subjectId)
        .doesNotContain(city.getId());
    assertThat(
            jdbc.queryForList(
                "SELECT entity_key FROM exchange_change"
                    + " WHERE tx = (pg_current_xact_id()::text)::bigint AND resource = 'SHIP'",
                String.class))
        .containsExactly(ship.toString());
  }

  @Test
  void theStationOfTheOldObject_isWithoutAPlace_andTheOneOfTheNewObjectGetsIt() {
    SpaceStation atA = station("Krt Gate A", placeId);
    SpaceStation atB = station("Krt Gate B", targetId);
    Location place = locationRepository.findById(placeId).orElseThrow();
    place.setSpaceStation(atA);
    locationRepository.saveAndFlush(place);
    final Instant before = Instant.now();

    relink();

    assertThat(locationRepository.findById(placeId).orElseThrow().getSpaceStation()).isEqualTo(atB);
    assertThat(guidOf(linkOf(StarmapPlaceKind.SPACE_STATION, atA.getId()))).isEqualTo(guidA);
    assertThat(stationRepository.findEarliestStoragePlaceMissingSince(Set.of(atA.getId())))
        .hasValueSatisfying(since -> assertThat(since).isAfterOrEqualTo(before));
  }

  @Test
  void aStationLinkedAfterThePlaceExists_isItsStation_offersItsRefinery_andKeepsItsLink() {
    SpaceStation gate = station("Krt Gate", targetId);
    UUID ship = ship();
    jdbc.update(
        "UPDATE space_station SET has_refinery_terminal = true, id_space_station = ? WHERE id = ?",
        GATE_UEX_ID,
        gate.getId());
    jdbc.update("DELETE FROM exchange_change WHERE tx = (pg_current_xact_id()::text)::bigint");
    assertThat(refineryPlaces()).doesNotContain(placeId);

    StarmapPlaceLinkDto row = setStation(gate, targetId);

    assertThat(row.storagePlaceId()).isEqualTo(placeId);
    assertThat(refineryPlaces()).contains(placeId);
    assertThat(
            jdbc.queryForList(
                "SELECT entity_key FROM exchange_change"
                    + " WHERE tx = (pg_current_xact_id()::text)::bigint AND resource = 'SHIP'",
                String.class))
        .containsExactly(ship.toString());
    assertThatThrownBy(() ->
            adminService.changeLink(
                new StarmapLinkChange(
                    StarmapPlaceKind.SPACE_STATION,
                    gate.getId(),
                    StarmapLinkAction.CLEAR,
                    null,
                    null,
                    false,
                    placeId,
                    true)))
        .isInstanceOf(BusinessConflictException.class);
  }

  @Test
  void aLiveStation_takesThePlaceOfTheOneUexNoLongerReports() {
    SpaceStation gone = station("Krt Old Gate", placeId);
    referenceStation(gone);
    gone.setIsAvailableLive(false);
    stationRepository.saveAndFlush(gone);
    SpaceStation next = station("Krt New Gate", targetId);
    final Instant before = Instant.now();

    setStation(next, targetId);

    assertThat(locationRepository.findById(placeId).orElseThrow().getSpaceStation())
        .isEqualTo(next);
    assertThat(stationRepository.findEarliestStoragePlaceMissingSince(Set.of(gone.getId())))
        .hasValueSatisfying(since -> assertThat(since).isAfterOrEqualTo(before));
  }

  @Test
  void aStationThatGoesOfflineInUex_leavesThePlaceToTheLiveOneOnItsObject() {
    SpaceStation gone = station("Krt Old Gate", placeId);
    referenceStation(gone);
    SpaceStation next = station("Krt New Gate", placeId);
    placeStations.completeReferences();
    assertThat(locationRepository.findById(placeId).orElseThrow().getSpaceStation())
        .isEqualTo(gone);
    gone.setIsAvailableLive(false);
    stationRepository.saveAndFlush(gone);

    placeStations.completeReferences();

    assertThat(locationRepository.findById(placeId).orElseThrow().getSpaceStation())
        .isEqualTo(next);
  }

  @Test
  void aStationOfAnotherPlace_isNeverTaken() {
    SpaceStation gate = station("Krt Gate", placeId);
    storagePlace(targetId, "Krt Second Depot", null, gate);

    placeStations.completeReferences();

    assertThat(locationRepository.findById(placeId).orElseThrow().getSpaceStation()).isNull();
    assertThat(locationRepository.findById(targetId).orElseThrow().getSpaceStation())
        .isEqualTo(gate);
  }

  @Test
  void aSecondStation_leavesTheLiveOneOfThePlace() {
    SpaceStation first = station("Krt First Gate", placeId);
    referenceStation(first);
    SpaceStation second = station("Krt Second Gate", targetId);

    StarmapPlaceLinkDto row = setStation(second, targetId);

    assertThat(row.storagePlaceId()).isNull();
    assertThat(locationRepository.findById(placeId).orElseThrow().getSpaceStation())
        .isEqualTo(first);
  }

  @Test
  void aLinkSetWithoutNamingThePlace_isRefused_exceptOnThePlacesOwnObject() {
    assertThatThrownBy(() ->
            adminService.changeLink(
                new StarmapLinkChange(
                    StarmapPlaceKind.CITY,
                    city.getId(),
                    StarmapLinkAction.SET,
                    new SeenStarmapObject(targetId, guidB),
                    null,
                    false,
                    placeId,
                    false)))
        .isInstanceOf(BusinessConflictException.class);
    assertUnmoved();

    adminService.changeLink(
        new StarmapLinkChange(
            StarmapPlaceKind.CITY,
            city.getId(),
            StarmapLinkAction.SET,
            new SeenStarmapObject(placeId, guidA),
            null,
            false,
            placeId,
            false));
    assertThat(placeRows.row(StarmapPlaceKind.CITY, city.getId()).orElseThrow().manual()).isTrue();
  }

  @Test
  void anObjectThatCarriesAPlace_takesNoOther() {
    storagePlace(targetId, "Krt Second Depot", null, null);

    assertThatThrownBy(this::relink).isInstanceOf(BusinessConflictException.class);
    assertUnmoved();
  }

  @Test
  void anObjectThatLeftTheGame_takesNoPlace() {
    StarmapObject target = objectRepository.findById(targetId).orElseThrow();
    target.setP4kDeletedAt(Instant.now());
    objectRepository.saveAndFlush(target);

    assertThatThrownBy(this::relink).isInstanceOf(BusinessConflictException.class);
    assertUnmoved();
  }

  @Test
  void aLinkThatChangedMeanwhile_isAConflict() {
    link(StarmapPlaceKind.CITY, city.getId(), null);

    assertThatThrownBy(this::relink).isInstanceOf(ObjectOptimisticLockingFailureException.class);
    assertUnmoved();
  }

  @Test
  void anotherPlaceThanTheConfirmedOne_isAConflict() {
    assertThatThrownBy(() -> relink(UUID.randomUUID()))
        .isInstanceOf(BusinessConflictException.class);
    assertUnmoved();
  }

  @Test
  void aTargetOrAPlace_whoseIdStandsForAnotherObjectByNow_isAConflict() {
    SeenStarmapObject target = new SeenStarmapObject(targetId, guidB);
    SeenStarmapObject place = new SeenStarmapObject(placeId, guidA);

    assertThatThrownBy(() -> relink(new SeenStarmapObject(targetId, UUID.randomUUID()), place))
        .isInstanceOf(BusinessConflictException.class);
    assertThatThrownBy(() -> relink(target, new SeenStarmapObject(placeId, UUID.randomUUID())))
        .isInstanceOf(BusinessConflictException.class);

    assertUnmoved();
  }

  @Test
  void aLinkToAnIdThatStandsForAnotherObjectByNow_isAConflict() {
    SpaceStation gate = station("Krt Gate", targetId);
    relink();

    assertThatThrownBy(() -> setStation(gate, placeId))
        .isInstanceOf(BusinessConflictException.class);

    assertThat(linkOf(StarmapPlaceKind.SPACE_STATION, gate.getId())).isEqualTo(placeId);
    assertThat(placeRows.row(StarmapPlaceKind.SPACE_STATION, gate.getId()).orElseThrow().manual())
        .isFalse();
  }

  @Test
  void aMoveWhileAnImportRuns_isAConflict() throws Exception {
    assertRefusedWhileAnImportRuns(this::relink);
    assertUnmoved();
  }

  @Test
  void aLinkChangeWhileAnImportRuns_isAConflict() throws Exception {
    SpaceStation gate = station("Krt Gate", targetId);

    assertRefusedWhileAnImportRuns(() -> setStation(gate, placeId));

    assertThat(linkOf(StarmapPlaceKind.SPACE_STATION, gate.getId())).isEqualTo(targetId);
    assertThat(placeRows.row(StarmapPlaceKind.SPACE_STATION, gate.getId()).orElseThrow().manual())
        .isFalse();
    assertThat(locationRepository.findById(placeId).orElseThrow().getSpaceStation()).isNull();
  }

  @Test
  void aMoveWhileAnotherAdminChangesALink_waitsForIt() throws Exception {
    duringAnotherAdminsChange(this::relink);

    assertThat(guidOf(placeId)).isEqualTo(guidB);
  }

  @Test
  void aLinkChangeWhileAnotherAdminChangesALink_waitsForIt() throws Exception {
    SpaceStation gate = station("Krt Gate", targetId);

    duringAnotherAdminsChange(() -> setStation(gate, targetId));

    assertThat(linkOf(StarmapPlaceKind.SPACE_STATION, gate.getId())).isEqualTo(placeId);
  }

  /**
   * Runs an admin's write while another thread holds the lock as another admin's change does, and
   * ends that change once the write waits.
   *
   * @param write the write
   */
  private void duringAnotherAdminsChange(@NotNull Callable<StarmapPlaceLinkDto> write)
      throws Exception {
    Thread writer = Thread.currentThread();
    CountDownLatch held = new CountDownLatch(1);
    CountDownLatch ended = new CountDownLatch(1);
    Thread other =
        Thread.ofVirtual()
            .start(() ->
                syncCoordinator.runExclusively(
                    "starmap link change",
                    () -> {
                      held.countDown();
                      await()
                          .atMost(Duration.ofSeconds(10))
                          .until(() ->
                              ended.getCount() == 0
                                  || writer.getState() == Thread.State.TIMED_WAITING);
                    }));
    held.await();
    try {
      write.call();
    } finally {
      ended.countDown();
      other.join();
    }
  }

  /**
   * Asserts that an admin's write is refused while another thread applies an import.
   *
   * @param write the write
   */
  private void assertRefusedWhileAnImportRuns(@NotNull ThrowingCallable write) throws Exception {
    CountDownLatch held = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    Thread apply =
        Thread.ofVirtual()
            .start(() ->
                syncCoordinator.runExclusively(
                    P4kImportJobRunner.APPLY_LOCK_LABEL,
                    () -> {
                      held.countDown();
                      awaitQuietly(release);
                    }));
    try {
      assertThat(held.await(10, TimeUnit.SECONDS)).isTrue();

      assertThatThrownBy(write)
          .isInstanceOf(BusinessConflictException.class)
          .hasMessageContaining("is running");
    } finally {
      release.countDown();
      apply.join();
    }
  }

  @Test
  void theProtectedLinkCase_namesThePlace_andMovesItToTheChosenObject() {
    StarmapObject gone = objectRepository.findById(placeId).orElseThrow();
    gone.setP4kDeletedAt(Instant.now());
    objectRepository.saveAndFlush(gone);
    object("Krt Lorville", "LandingZone", planet.getId());
    P4kReviewCase reviewCase = linkCase(city, P4kReviewReason.STARMAP_LINK_PROTECTED);

    P4kReviewOptions options = workspaceService.detail(reviewCase.getId()).options();
    assertThat(options.storagePlace())
        .isNotNull()
        .satisfies(place -> {
          assertThat(place.name()).isEqualTo(DEPOT);
          assertThat(place.objectPath()).endsWith("Krt Lorville");
        });
    assertThat(options.candidates())
        .hasSize(2)
        .extracting(P4kReviewCandidate::action)
        .containsOnly(P4kReviewAction.MOVE_STORAGE_PLACE);
    P4kReviewCandidate chosen =
        options.candidates().stream()
            .filter(candidate -> candidate.targetId().equals(targetId))
            .findFirst()
            .orElseThrow();

    apply(reviewCase, chosen);

    assertThat(guidOf(placeId)).isEqualTo(guidB);
    assertThat(caseRepository.findById(reviewCase.getId()).orElseThrow().getStatus())
        .isEqualTo(P4kReviewStatus.REVIEWED);
    assertThat(events(CatalogueAuditEventType.CATALOGUE_STORAGE_PLACE_RELINKED)).hasSize(1);
  }

  @Test
  void aLinkCase_isAppliedUnderTheLockOfTheImports() throws Exception {
    City area = fixtures.city("Krt Area", P4kStarmapFixtures.SYSTEM, "Krt Hurston");
    UUID areaObject = object("Krt Area", "LandingZone", planet.getId()).getId();
    P4kReviewCase reviewCase = linkCase(area, P4kReviewReason.STARMAP_LINK_NOT_FOUND);
    P4kReviewCandidate chosen =
        workspaceService.detail(reviewCase.getId()).options().candidates().getFirst();
    assertThat(chosen.action()).isEqualTo(P4kReviewAction.LINK_UEX_PLACE);
    assertThat(chosen.targetId()).isEqualTo(areaObject);

    assertRefusedWhileAnImportRuns(() -> apply(reviewCase, chosen));
    assertThat(linkOf(StarmapPlaceKind.CITY, area.getId())).isNull();

    apply(reviewCase, chosen);

    assertThat(linkOf(StarmapPlaceKind.CITY, area.getId())).isEqualTo(areaObject);
    assertThat(caseRepository.findById(reviewCase.getId()).orElseThrow().getStatus())
        .isEqualTo(P4kReviewStatus.REVIEWED);
    assertThat(events(CatalogueAuditEventType.CATALOGUE_STARMAP_LINK_SET)).hasSize(1);
  }

  @Test
  void aStationThatWouldJoinAPlace_needsTheAdminsConfirmation() {
    SpaceStation gate = station("Krt Gate", targetId);

    assertThatThrownBy(() ->
            adminService.changeLink(
                new StarmapLinkChange(
                    StarmapPlaceKind.SPACE_STATION,
                    gate.getId(),
                    StarmapLinkAction.SET,
                    new SeenStarmapObject(placeId, guidA),
                    null,
                    false,
                    targetId,
                    false)))
        .isInstanceOf(BusinessConflictException.class)
        .hasMessageContaining("does not confirm");
  }

  @Test
  void theObjectList_namesThePlaceOnAnObject() {
    assertThat(
            adminService
                .objects("krtstanton", "LandingZone", "Krt Lorville", PageRequest.of(0, 50))
                .getContent())
        .extracting(
            StarmapObjectAdminDto::id,
            StarmapObjectAdminDto::storagePlaceId,
            StarmapObjectAdminDto::storagePlaceName)
        .containsExactlyInAnyOrder(tuple(placeId, placeId, DEPOT), tuple(targetId, null, null));
  }

  @Test
  void theObjectSearch_ignoresBlanks_onBothSides() {
    UUID joined = object("KrtArea18", "LandingZone", planet.getId()).getId();

    assertThat(found("Krt Area 18")).containsExactly(joined);
    assertThat(found("krtlorville")).containsExactlyInAnyOrder(placeId, targetId);
  }

  @Test
  void theLinkSearch_ignoresBlanks_onBothSides() {
    UUID spaced = station("Krt Area 18", targetId).getId();
    UUID joined = station("KrtArea18 Port", targetId).getId();

    assertThat(stationsFound("krtarea18")).containsExactlyInAnyOrder(spaced, joined);
    assertThat(stationsFound(" Krt Area 18 ")).containsExactlyInAnyOrder(spaced, joined);
  }

  private List<UUID> stationsFound(String query) {
    return adminService
        .places(StarmapPlaceKind.SPACE_STATION, query, false, PageRequest.of(0, 50))
        .getContent()
        .stream()
        .map(StarmapPlaceLinkDto::id)
        .toList();
  }

  private List<UUID> found(String query) {
    return adminService.objects(null, null, query, PageRequest.of(0, 50)).getContent().stream()
        .map(StarmapObjectAdminDto::id)
        .toList();
  }

  @Test
  void aWrongLink_isTakenBack_andLeavesThePlaceAsItWas() {
    SpaceStation gate = station("Krt Gate", targetId);
    setStation(gate, targetId);
    UUID ship = ship();
    final Instant before = Instant.now();

    StarmapPlaceLinkDto row = leave(StarmapPlaceKind.SPACE_STATION, gate.getId(), true, false);

    assertThat(row.starmapObjectId()).isEqualTo(targetId);
    assertThat(row.manual()).isTrue();
    assertThat(row.storagePlaceId()).isNull();
    assertUnmoved();
    assertThat(locationRepository.findById(placeId).orElseThrow())
        .satisfies(place -> {
          assertThat(place.getName()).isEqualTo(DEPOT);
          assertThat(place.getCity()).isEqualTo(city);
          assertThat(place.getSpaceStation()).isNull();
        });
    assertThat(jdbc.queryForObject("SELECT location_id FROM ship WHERE id = ?", UUID.class, ship))
        .isEqualTo(placeId);
    assertThat(stationRepository.findEarliestStoragePlaceMissingSince(Set.of(gate.getId())))
        .hasValueSatisfying(since -> assertThat(since).isAfterOrEqualTo(before));
    adminService.changeLink(
        new StarmapLinkChange(
            StarmapPlaceKind.SPACE_STATION,
            gate.getId(),
            StarmapLinkAction.CLEAR,
            null,
            null,
            false,
            targetId,
            true));
    assertThat(linkOf(StarmapPlaceKind.SPACE_STATION, gate.getId())).isNull();
  }

  @Test
  void aCityThatLeavesItsPlace_isOneAuditEvent_andNamesThePlace() {
    leave(StarmapPlaceKind.CITY, city.getId(), false, false);

    assertThat(events(CatalogueAuditEventType.CATALOGUE_STARMAP_LINK_SET))
        .filteredOn(event -> city.getId().equals(event.subjectId()))
        .singleElement()
        .satisfies(event ->
            assertThat(event.details())
                .contains("starmapObjectId=" + targetId)
                .contains("leftStoragePlaceId=" + placeId)
                .doesNotContain(" storagePlaceId="));
    assertThat(locationRepository.findById(placeId).orElseThrow().getCity()).isNull();
  }

  @Test
  void anotherCityOnTheObject_takesThePlaceTheFirstOneLeaves() {
    City next = new City();
    next.setName("Krt New Lorville");
    next.setStarSystemName(P4kStarmapFixtures.SYSTEM);
    next.setIsAvailableLive(true);
    cityRepository.saveAndFlush(next);
    link(StarmapPlaceKind.CITY, next.getId(), placeId);

    leave(StarmapPlaceKind.CITY, city.getId(), false, false);

    assertThat(locationRepository.findById(placeId).orElseThrow().getCity()).isEqualTo(next);
    assertThat(events(CatalogueAuditEventType.CATALOGUE_STARMAP_LINK_SET))
        .filteredOn(event -> city.getId().equals(event.subjectId()))
        .singleElement()
        .satisfies(event ->
            assertThat(event.details())
                .contains("leftStoragePlaceId=" + placeId)
                .endsWith("leftStoragePlaceTakenBy=" + next.getId()));
  }

  @Test
  void aStationThatTakesThePlaceWithTheJoiningCity_isNamedInItsAuditEvent() {
    storagePlace(targetId, "Krt Second Depot", null, null);
    SpaceStation gate = station("Krt Gate", targetId);

    leave(StarmapPlaceKind.CITY, city.getId(), false, true);

    assertThat(locationRepository.findById(targetId).orElseThrow().getSpaceStation())
        .isEqualTo(gate);
    assertThat(events(CatalogueAuditEventType.CATALOGUE_STARMAP_LINK_SET))
        .filteredOn(event -> city.getId().equals(event.subjectId()))
        .singleElement()
        .satisfies(event ->
            assertThat(event.details())
                .contains(" storagePlaceId=" + targetId)
                .contains("storagePlaceTakenBy=" + gate.getId())
                .doesNotContain("leftStoragePlaceTakenBy"));
  }

  @Test
  void aStationThatReplacesTheOneUexNoLongerReports_namesItInTheAuditEvent() {
    SpaceStation gone = station("Krt Old Gate", placeId);
    referenceStation(gone);
    gone.setIsAvailableLive(false);
    stationRepository.saveAndFlush(gone);
    SpaceStation next = station("Krt New Gate", targetId);

    setStation(next, targetId);

    assertThat(events(CatalogueAuditEventType.CATALOGUE_STARMAP_LINK_SET))
        .filteredOn(event -> next.getId().equals(event.subjectId()))
        .singleElement()
        .satisfies(event ->
            assertThat(event.details())
                .contains(" storagePlaceId=" + placeId)
                .endsWith("replacedRowIds=" + gone.getId())
                .doesNotContain("TakenBy"));
  }

  @Test
  void aCityThatLeavesItsPlaceForAnotherOne_joinsItOnlyWhenConfirmed() {
    storagePlace(targetId, "Krt Second Depot", null, null);

    StarmapPlaceLinkDto row = leave(StarmapPlaceKind.CITY, city.getId(), false, true);

    assertThat(row.storagePlaceId()).isEqualTo(targetId);
    assertThat(locationRepository.findById(placeId).orElseThrow().getCity()).isNull();
    assertThat(locationRepository.findById(targetId).orElseThrow().getCity()).isEqualTo(city);
    assertThat(events(CatalogueAuditEventType.CATALOGUE_STARMAP_LINK_SET))
        .filteredOn(event -> city.getId().equals(event.subjectId()))
        .singleElement()
        .satisfies(event ->
            assertThat(event.details())
                .contains("leftStoragePlaceId=" + placeId)
                .contains(" storagePlaceId=" + targetId));
  }

  @Test
  void aCityThatWouldLeaveItsPlaceForAnotherOneUnconfirmed_isRefused() {
    storagePlace(targetId, "Krt Second Depot", null, null);

    assertThatThrownBy(() -> leave(StarmapPlaceKind.CITY, city.getId(), false, false))
        .isInstanceOf(BusinessConflictException.class)
        .hasMessageContaining("does not confirm");
  }

  @Test
  void aPlaceTheRowDoesNotHave_orTheRowsOwnObject_isNoPlaceToLeave() {
    SeenStarmapObject own = new SeenStarmapObject(placeId, guidA);
    SeenStarmapObject other = new SeenStarmapObject(targetId, guidB);

    for (StarmapLinkChange change :
        List.of(
            leaving(city.getId(), own, own),
            leaving(city.getId(), other, other),
            leaving(city.getId(), other, new SeenStarmapObject(placeId, UUID.randomUUID())))) {
      assertThatThrownBy(() -> adminService.changeLink(change))
          .isInstanceOf(BusinessConflictException.class);
    }
    assertUnmoved();
    assertThat(locationRepository.findById(placeId).orElseThrow().getCity()).isEqualTo(city);
  }

  /**
   * Links a row on the place's object to the other one and leaves the place where it is.
   *
   * @param kind the row's table
   * @param rowId the row
   * @param manual whether an admin set the row's present link
   * @param joins whether the admin confirmed that the other object's place takes the row
   * @return the row
   */
  @NotNull
  private StarmapPlaceLinkDto leave(
      @NotNull StarmapPlaceKind kind, @NotNull UUID rowId, boolean manual, boolean joins) {
    return adminService.changeLink(
        new StarmapLinkChange(
            kind,
            rowId,
            StarmapLinkAction.SET,
            new SeenStarmapObject(targetId, guidB),
            new SeenStarmapObject(placeId, guidA),
            joins,
            placeId,
            manual));
  }

  /**
   * A change of the city's link that leaves a storage place behind.
   *
   * @param cityId the city
   * @param target the object to link
   * @param left the storage place left behind
   * @return the change
   */
  @NotNull
  private StarmapLinkChange leaving(
      @NotNull UUID cityId, @NotNull SeenStarmapObject target, @NotNull SeenStarmapObject left) {
    return new StarmapLinkChange(
        StarmapPlaceKind.CITY, cityId, StarmapLinkAction.SET, target, left, true, placeId, false);
  }

  /** Asserts that the place still stands for its first object and nothing recorded a move. */
  private void assertUnmoved() {
    assertThat(guidOf(placeId)).isEqualTo(guidA);
    assertThat(guidOf(targetId)).isEqualTo(guidB);
    assertThat(events(CatalogueAuditEventType.CATALOGUE_STORAGE_PLACE_RELINKED)).isEmpty();
  }

  /**
   * Relinks the city from its place's object to the other one, as the admin confirmed it.
   *
   * @return the city's row
   */
  @NotNull
  private StarmapPlaceLinkDto relink() {
    return relink(placeId);
  }

  @NotNull
  private StarmapPlaceLinkDto relink(@NotNull UUID expectedPlaceId) {
    return relink(
        new SeenStarmapObject(targetId, guidB), new SeenStarmapObject(expectedPlaceId, guidA));
  }

  @NotNull
  private StarmapPlaceLinkDto relink(
      @NotNull SeenStarmapObject target, @NotNull SeenStarmapObject place) {
    return adminService.relinkStoragePlace(
        new StoragePlaceRelinker.Relink(
            StarmapPlaceKind.CITY, city.getId(), target, place, placeId, false));
  }

  /**
   * Applies a proposal of a review case.
   *
   * @param reviewCase the case
   * @param chosen the proposal
   */
  private void apply(@NotNull P4kReviewCase reviewCase, @NotNull P4kReviewCandidate chosen) {
    workspaceService.apply(
        reviewCase.getId(),
        new P4kReviewApplyRequest(
            chosen.action(),
            chosen.targetId(),
            chosen.targetVersion(),
            chosen.subjectVersion(),
            reviewCase.getVersion()),
        ADMIN);
  }

  /**
   * Stores the case the import opens for a city's link.
   *
   * @param subject the city
   * @param reason the reason of the case
   * @return the open case
   */
  @NotNull
  private P4kReviewCase linkCase(@NotNull City subject, @NotNull P4kReviewReason reason) {
    UUID run = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO p4k_import_run (id, channel, build_branch, build_version, change_number,"
            + " build_id, created_by, applied_at)"
            + " VALUES (?, 'LIVE', 'sc-alpha-4.10', '4.10.3', 1, 'relink-test-build', ?, now())",
        run,
        ADMIN);
    P4kReviewCase reviewCase = new P4kReviewCase();
    reviewCase.setKind(P4kKind.STARMAP_OBJECT);
    reviewCase.setGuid(P4kStarmapLinker.caseGuid(StarmapPlaceKind.CITY, subject.getId()));
    reviewCase.setReason(reason);
    reviewCase.setStatus(P4kReviewStatus.OPEN);
    reviewCase.setFirstRunId(run);
    reviewCase.setLastRunId(run);
    P4kImportChange report = new P4kImportChange();
    report.setRunId(run);
    report.setKind(P4kKind.STARMAP_OBJECT);
    report.setGuid(reviewCase.getGuid());
    report.setChangeType(P4kChangeType.REVIEW);
    report.setFieldName(reason.name());
    report.setClassName(StarmapPlaceKind.CITY.getTable());
    report.setNameEn(subject.getName());
    changeRepository.saveAndFlush(report);
    return caseRepository.saveAndFlush(reviewCase);
  }

  @NotNull
  private StarmapObject object(
      @NotNull String name, @NotNull String type, @Nullable UUID parentId) {
    StarmapObject object = new StarmapObject();
    object.setP4kUuid(UUID.randomUUID());
    object.setClassName(name.replace(' ', '_'));
    object.setName(name);
    object.setType(type);
    object.setStarSystem("krtstanton");
    object.setParentId(parentId);
    return objectRepository.saveAndFlush(object);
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
   * Links a space station to the place's object by hand.
   *
   * @param station the station
   * @param linkedBefore the object it links to so far
   * @return the station's row
   */
  @NotNull
  private StarmapPlaceLinkDto setStation(
      @NotNull SpaceStation station, @NotNull UUID linkedBefore) {
    return adminService.changeLink(
        new StarmapLinkChange(
            StarmapPlaceKind.SPACE_STATION,
            station.getId(),
            StarmapLinkAction.SET,
            new SeenStarmapObject(placeId, guidA),
            null,
            true,
            linkedBefore,
            false));
  }

  private void referenceStation(@NotNull SpaceStation station) {
    Location place = locationRepository.findById(placeId).orElseThrow();
    place.setSpaceStation(station);
    locationRepository.saveAndFlush(place);
  }

  @NotNull
  private List<UUID> refineryPlaces() {
    return locationRepository.findLocationsWithRefinery().stream().map(Location::getId).toList();
  }

  @NotNull
  private SpaceStation station(@NotNull String name, @NotNull UUID objectId) {
    SpaceStation station = new SpaceStation();
    station.setName(name);
    station.setStarSystemName(P4kStarmapFixtures.SYSTEM);
    station.setIsAvailableLive(true);
    stationRepository.saveAndFlush(station);
    link(StarmapPlaceKind.SPACE_STATION, station.getId(), objectId);
    return station;
  }

  @NotNull
  private UUID terminal(@NotNull UUID objectId) {
    UUID terminal = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO terminal (id, name, starmap_object_id) VALUES (?, 'Krt Terminal', ?)",
        terminal,
        objectId);
    return terminal;
  }

  private void link(@NotNull StarmapPlaceKind kind, @NotNull UUID rowId, @Nullable UUID objectId) {
    assertThat(
            jdbc.update(
                "UPDATE " + kind.getTable() + " SET starmap_object_id = ? WHERE id = ?",
                objectId,
                rowId))
        .isOne();
  }

  /**
   * Stores a ship of a member of its own at the place.
   *
   * @return the ship's id
   */
  @NotNull
  private UUID ship() {
    ShipType type = new ShipType();
    type.setName("relink-type-" + UUID.randomUUID());
    UUID ship = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO ship (id, name, ship_type_id, owner_id, location_id) VALUES (?, 'S', ?, ?, ?)",
        ship,
        shipTypeRepository.saveAndFlush(type).getId(),
        member(),
        placeId);
    return ship;
  }

  private UUID guidOf(@NotNull UUID objectId) {
    return objectRepository.findById(objectId).orElseThrow().getP4kUuid();
  }

  private UUID linkOf(StarmapPlaceKind kind, UUID rowId) {
    return placeRows.row(kind, rowId).orElseThrow().starmapObjectId();
  }

  @NotNull
  private List<AuditEventDto> events(@NotNull CatalogueAuditEventType type) {
    return auditService
        .getEvents(AuditDomain.CATALOGUE, null, null, null, type, null, PageRequest.of(0, 50))
        .getContent();
  }

  /**
   * Waits for a latch, keeping the thread's interrupt flag.
   *
   * @param latch the latch
   */
  private static void awaitQuietly(CountDownLatch latch) {
    try {
      latch.await();
    } catch (InterruptedException _) {
      Thread.currentThread().interrupt();
    }
  }

  private UUID member() {
    User member = new User();
    member.setId(UUID.randomUUID());
    member.setUsername("relink-" + UUID.randomUUID());
    member.setApprovalStatus(ApprovalStatus.ACTIVE);
    return userRepository.saveAndFlush(member).getId();
  }

  private void danger(
      @NotNull UUID member, @NotNull UUID objectId, int rating, @NotNull String reportedAt) {
    jdbc.update(
        """
        INSERT INTO trade_route_stop_rating
          (id, user_id, scale, place_id, rating, reported_at, report_day, origin)
        VALUES (gen_random_uuid(), ?, 'DANGER', ?, ?, CAST(? AS TIMESTAMPTZ),
                CAST(CAST(? AS TIMESTAMPTZ) AT TIME ZONE 'UTC' AS DATE), 'web')
        """,
        member,
        objectId,
        rating,
        reportedAt,
        reportedAt);
  }

  private List<Integer> dangersOf(@NotNull UUID objectId) {
    return jdbc.queryForList(
        "SELECT rating FROM trade_route_stop_rating WHERE place_id = ? ORDER BY reported_at",
        Integer.class,
        objectId);
  }
}
