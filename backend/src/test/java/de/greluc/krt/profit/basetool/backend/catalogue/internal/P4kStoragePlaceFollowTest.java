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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.identity.api.ApprovalStatus;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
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

  /** The name of a second city in UEX and in the game. */
  private static final String HARBOUR = "Krt Harbour";

  /** The dataset of the storage registrations. */
  private static final String INVENTORIES = "placements.locationInventories";

  /** Enough objects for one vanished object to stay below the mass guard. */
  private static final int FILLERS = 40;

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private P4kReviewCaseRepository caseRepository;
  @Autowired private P4kCorrectionRepository correctionRepository;
  @Autowired private StarmapObjectRepository objectRepository;
  @Autowired private StarmapObjectRedirectRepository redirectRepository;
  @Autowired private StarSystemRepository starSystemRepository;
  @Autowired private PlanetRepository planetRepository;
  @Autowired private CityRepository cityRepository;
  @Autowired private SpaceStationRepository stationRepository;
  @Autowired private OutpostRepository outpostRepository;
  @Autowired private LocationRepository locationRepository;
  @Autowired private P4kStarmapReviewActions reviewActions;
  @Autowired private StarmapPlaceRows placeRows;
  @Autowired private StarmapAdminService adminService;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private UserRepository userRepository;
  @Autowired private AuditService auditService;
  @Autowired private StarmapObjectMover mover;
  @Autowired private JdbcTemplate jdbc;

  private final List<UUID> caseGuids = new ArrayList<>(List.of(OLD, NEXT, TWIN));

  private P4kImportRuns runs;
  private P4kStarmapFixtures fixtures;
  private City city;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
    fixtures = new P4kStarmapFixtures(starSystemRepository, planetRepository, cityRepository);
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
  void theDangerReportsOfTheAbsorbedObject_moveToThePlace_andTheNewerOfOneDayStays() {
    UUID placeId = placeOnCity();
    runs.apply(partialTree(lorville(NEXT)), false);
    UUID absorbed = objectRepository.findByP4kUuid(NEXT).orElseThrow().getId();
    UUID member = member();
    danger(member, placeId, 2, "2954-06-14T12:00:00Z");
    danger(member, absorbed, 5, "2954-06-14T11:00:00Z");
    danger(member, placeId, 1, "2954-06-15T11:00:00Z");
    danger(member, absorbed, 4, "2954-06-15T12:00:00Z");
    danger(member(), absorbed, 3, "2954-06-16T12:00:00Z");

    mover.absorb(placeId, absorbed);

    assertThat(dangersOf(placeId)).containsExactly(2, 4, 3);
  }

  @Test
  void theAbsorbedObject_redirectsToThePlace() {
    UUID placeId = placeOnCity();

    runs.apply(tree(lorville(NEXT)), false);

    UUID absorbed =
        redirectRepository.findPairs().stream()
            .filter(pair -> placeId.equals(pair.toId()))
            .map(CatalogueRedirectPair::fromId)
            .findFirst()
            .orElseThrow();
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
  void twoPossibleSuccessors_moveNothing_andOpenOneCase_alsoWhenOneIsLeft() {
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

    assertHeldForReview(placeId);
  }

  @ParameterizedTest
  @ValueSource(strings = {"type", "parent", "position"})
  void aNamesakeTheCatalogueCannotReadFully_movesNothing_andOpensOneCase(String field) {
    UUID placeId = placeOnCity();
    ObjectNode root = nodes(lorville(NEXT), lorville(TWIN));
    unreadFact(root, TWIN, field);

    runs.apply(withoutStorage(root), false);

    assertHeldForReview(placeId);
  }

  @Test
  void aNamesakeBelowAnObjectWithoutAReadableParent_movesNothing_andOpensOneCase() {
    UUID placeId = placeOnCity();
    ObjectNode root =
        nodes(
            lorville(NEXT),
            child(DISTRICT, HURSTON),
            P4kStarmapFixtures.object(TWIN, "LandingZone", LORVILLE, DISTRICT));
    unread(root, DISTRICT, "parent");

    runs.apply(withoutStorage(root), false);

    assertHeldForReview(placeId);
  }

  @Test
  void aNamesakeBelowAnObjectTheCatalogueDoesNotList_movesNothing_andOpensOneCase() {
    UUID placeId = placeOnCity();

    runs.apply(
        tree(lorville(NEXT), P4kStarmapFixtures.object(TWIN, "LandingZone", LORVILLE, DISTRICT)),
        false);

    assertHeldForReview(placeId);
  }

  @Test
  void theOnlyMatch_movesThePlace_alsoWithoutAPosition() {
    UUID placeId = placeOnCity();
    ObjectNode next = lorville(NEXT);
    next.putNull("position");

    runs.apply(tree(next), false);

    assertThat(objectRepository.findById(placeId).orElseThrow().getP4kUuid()).isEqualTo(NEXT);
    assertThat(cases()).isEmpty();
  }

  @Test
  void aNamesakeBelowAnotherParent_movesNothing_andOpensOneCase() {
    UUID placeId = placeOnCity();

    runs.apply(
        tree(lorville(NEXT), P4kStarmapFixtures.object(TWIN, "LandingZone", LORVILLE, SYSTEM)),
        false);

    assertHeldForReview(placeId);
  }

  @Test
  void aMatchOfALastListingThatWasPartial_movesNothing_andOpensOneCase() {
    UUID placeId = placeOnCity();
    runs.apply(partialTree(lorville(OLD)), false);

    runs.apply(tree(lorville(NEXT)), false);

    assertHeldForReview(placeId);
  }

  @Test
  void aMatchTheLastListingHeldWithoutAReadableGuid_movesNothing_andOpensOneCase() {
    UUID placeId = placeOnCity();
    ObjectNode root = nodes(lorville(OLD), lorville(NEXT));
    unread(root, NEXT, "guid");
    runs.apply(withoutStorage(root), false);

    runs.apply(tree(lorville(NEXT)), false);

    assertHeldForReview(placeId);
  }

  @Test
  void aMatchAfterAListingTheMassGuardHeldBack_movesThePlace() {
    UUID placeId = placeOnCity();
    runs.apply(shrunk(lorville(OLD)), false);

    runs.apply(tree(lorville(NEXT)), false);

    assertThat(objectRepository.findById(placeId).orElseThrow().getP4kUuid()).isEqualTo(NEXT);
  }

  @Test
  void anObjectTheCityOfAnotherPlaceMatches_movesNothing_andOpensOneCase() {
    UUID placeId = placeOnCity();
    ObjectNode harbour = harbour(TWIN);
    runs.apply(tree(lorville(OLD), harbour), false);
    City second = fixtures.city(LORVILLE, P4kStarmapFixtures.SYSTEM, "Krt Hurston");
    placeOf(second, TWIN);

    runs.apply(tree(lorville(NEXT), harbour), false);

    assertHeldForReview(placeId);
  }

  @Test
  void anObjectTheImportLinksByAnotherNameOfTheStation_holdsThePlace() {
    SpaceStation station = gate();
    station.setNickname("Krt Gate");
    UUID placeId = place(null, stationRepository.saveAndFlush(station));

    runs.apply(
        tree(
            P4kStarmapFixtures.object(TWIN, "Outpost", "Krt Lorville Gate", HURSTON),
            P4kStarmapFixtures.object(NEXT, "Manmade", "Krt Gate", HURSTON)),
        false);

    assertHeldForReview(placeId);
  }

  @Test
  void theOnlyObjectOfTwoStations_movesNoPlace() {
    UUID placeId = placeOnCity();
    runs.apply(
        tree(
            lorville(OLD),
            P4kStarmapFixtures.object(TWIN, "Manmade", "Krt Lorville Gate", HURSTON)),
        false);
    SpaceStation station = gate();
    station.setNickname(LORVILLE);
    UUID stationPlace = objectRepository.findByP4kUuid(TWIN).orElseThrow().getId();
    storagePlace(stationPlace, "Krt Second Depot", null, stationRepository.saveAndFlush(station));

    runs.apply(
        tree(
            lorville(NEXT),
            P4kStarmapFixtures.object(DISTRICT, "Outpost", "Krt Lorville Gate", HURSTON)),
        false);

    assertThat(objectRepository.findById(placeId).orElseThrow().getP4kUuid()).isEqualTo(OLD);
    assertThat(objectRepository.findById(stationPlace).orElseThrow().getP4kUuid()).isEqualTo(TWIN);
    assertThat(moves()).isEmpty();
  }

  @Test
  void aNamesakeTheGameOnceHadBesideTheOldObject_movesNothing_whenItReturnsAlone() {
    UUID placeId = placeOnCity();
    runs.apply(tree(lorville(OLD), lorville(TWIN)), false);
    runs.apply(tree(lorville(OLD)), false);

    runs.apply(tree(lorville(TWIN)), false);

    assertHeldForReview(placeId);
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void aNamesakeThatVanishesWithTheOldObject_holdsThePlace_belowEitherParent(boolean samePlanet) {
    UUID parent = samePlanet ? HURSTON : SYSTEM;
    UUID placeId = placeOnCity();
    runs.apply(tree(lorville(OLD), lorvilleBelow(TWIN, parent)), false);

    runs.apply(tree(lorvilleBelow(NEXT, parent)), false);

    assertHeldForReview(placeId);
  }

  @Test
  void aNamesakeThatVanishedOneRunBeforeTheOldObject_holdsThePlace() {
    UUID placeId = placeOnCity();
    runs.apply(tree(lorville(OLD), lorville(TWIN)), false);
    runs.apply(tree(lorville(OLD)), false);

    runs.apply(tree(lorville(NEXT)), false);

    assertHeldForReview(placeId);
  }

  @Test
  void aStationThatChangedItsGuidBeforeItGotAPlace_keepsThePlaceAtEachLaterChange() {
    runs.apply(tree(lorville(TWIN)), false);
    UUID placeId = placeOf(city, TWIN);

    runs.apply(tree(lorville(NEXT)), false);
    assertThat(objectRepository.findById(placeId).orElseThrow().getP4kUuid()).isEqualTo(NEXT);

    runs.apply(tree(lorville(DISTRICT)), false);
    assertThat(objectRepository.findById(placeId).orElseThrow().getP4kUuid()).isEqualTo(DISTRICT);
    assertThat(objectRepository.findByP4kUuid(OLD)).isPresent();
    assertThat(cases()).isEmpty();
  }

  @Test
  void aNamesakeAnAdminHid_holdsThePlace() {
    UUID placeId = placeOnCity();
    runs.apply(tree(lorville(OLD), lorville(TWIN)), false);
    StarmapObject twin = objectRepository.findByP4kUuid(TWIN).orElseThrow();
    twin.setP4kHiddenAt(Instant.now());
    objectRepository.saveAndFlush(twin);

    runs.apply(tree(lorville(NEXT), lorville(TWIN)), false);

    assertHeldForReview(placeId);
  }

  @ParameterizedTest
  @EnumSource(
      value = StarmapPlaceKind.class,
      names = {"OUTPOST", "POI"})
  void anOutpostOrPointOfInterestOfTheName_holdsThePlace(StarmapPlaceKind kind) {
    UUID placeId = placeOnCity();
    jdbc.update(
        "INSERT INTO "
            + kind.getTable()
            + " (id, version, name, star_system_name, is_available_live)"
            + " VALUES (gen_random_uuid(), 0, ?, ?, true)",
        LORVILLE,
        P4kStarmapFixtures.SYSTEM);

    runs.apply(tree(P4kStarmapFixtures.object(NEXT, "Manmade", LORVILLE, HURSTON)), false);

    assertHeldForReview(placeId);
  }

  @ParameterizedTest
  @EnumSource(
      value = P4kReviewResolution.class,
      names = {"KEEP", "APPLIED"})
  void theLossOfAPlace_opensACase_alsoWhenAnAdminClosedItsLinkCaseBefore(
      P4kReviewResolution resolution) {
    UUID placeId = placeOnCity();
    runs.apply(tree(lorville(OLD), lorville(TWIN)), false);
    close(P4kReviewReason.STARMAP_LINK_PROTECTED, resolution);

    runs.apply(tree(lorville(TWIN)), false);

    assertThat(objectRepository.findById(placeId).orElseThrow().getP4kDeletedAt()).isNotNull();
    assertThat(cases())
        .singleElement()
        .satisfies(c -> {
          assertThat(c.getReason()).isEqualTo(P4kReviewReason.STORAGE_PLACE_OBJECT_GONE);
          assertThat(c.getRowId()).isEqualTo(placeId);
        });
  }

  @Test
  void aNamesakeFirstListedByARunThatCouldNotReadEveryGuid_movesNothing_andOpensOneCase() {
    UUID placeId = placeOnCity();
    ObjectNode root = nodes(lorville(OLD), lorville(NEXT));
    unread(root, OLD, "guid");
    runs.apply(withoutStorage(root), false);

    runs.apply(tree(lorville(NEXT)), false);

    assertHeldForReview(placeId);
  }

  @Test
  void aMatchAfterTheObjectWasGoneForLongerThanOneRun_movesNothing_andOpensOneCase() {
    UUID placeId = placeOnCity();
    runs.apply(tree(), false);

    runs.apply(tree(lorville(NEXT)), false);

    assertHeldForReview(placeId);
  }

  @Test
  void anObjectAnAdminLinkedToAnOutpost_movesNothing_andOpensOneCase() {
    UUID placeId = placeOnCity();
    runs.apply(partialTree(lorville(NEXT)), false);
    Outpost outpost = new Outpost();
    outpost.setName("Krt Other Outpost");
    outpost.setStarSystemName(P4kStarmapFixtures.SYSTEM);
    outpost.setIsAvailableLive(true);
    outpostRepository.saveAndFlush(outpost);
    adminService.changeLink(
        new StarmapLinkChange(
            StarmapPlaceKind.OUTPOST,
            outpost.getId(),
            StarmapLinkAction.SET,
            P4kStarmapFixtures.seen(objectRepository.findByP4kUuid(NEXT).orElseThrow()),
            null,
            false,
            null,
            false));

    runs.apply(tree(lorville(NEXT)), false);

    assertHeldForReview(placeId);
  }

  @Test
  void theCaseOfAnObjectAHeldBackSweepDidNotMark_asksForACheck() {
    UUID placeId = placeOnCity();
    runs.apply(tree(lorville(OLD), lorville(NEXT)), false);

    runs.apply(shrunk(lorville(NEXT)), false);

    assertHeldForReview(placeId);
    assertThat(objectRepository.findById(placeId).orElseThrow().getP4kDeletedAt()).isNull();
    assertThat(reviewActions.options(source(cases().getFirst()), null).readiness())
        .isEqualTo(P4kReviewReadiness.CHECK_REQUIRED);
  }

  @Test
  void aSweepTheMassGuardHoldsBack_movesNoPlace_whoseCityUexRenamed() {
    UUID placeId = placeOnCity();
    city.setName(HARBOUR);
    cityRepository.saveAndFlush(city);

    runs.apply(shrunk(harbour(NEXT)), false);

    assertHeldForReview(placeId);
  }

  @ParameterizedTest
  @CsvSource({"LandingZone, Krt Lorville Port", "Moon, Krt Lorville"})
  void aNewObjectOfAnotherSpellingOrType_movesNothing_andOpensOneCase(String type, String name) {
    UUID placeId = placeOnCity();

    runs.apply(tree(P4kStarmapFixtures.object(NEXT, type, name, HURSTON)), false);

    assertHeldForReview(placeId);
  }

  @Test
  void aNamesakeTheCatalogueListedBesideTheOldObject_movesNothing_andOpensOneCase() {
    UUID placeId = placeOnCity();
    runs.apply(tree(lorville(OLD), lorville(TWIN)), false);

    runs.apply(tree(lorville(TWIN)), false);

    assertHeldForReview(placeId);
  }

  @Test
  void aNamesakeThatLeftTheGameWithTheOldObjectAndReturnsAlone_movesNothing_andOpensOneCase() {
    UUID placeId = placeOnCity();
    runs.apply(tree(lorville(OLD), lorville(TWIN)), false);
    runs.apply(tree(), false);

    runs.apply(tree(lorville(TWIN)), false);

    assertHeldForReview(placeId);
  }

  @Test
  void anObjectAnotherCityLinksTo_isNoSuccessor_andOpensOneCase() {
    UUID placeId = placeOnCity();
    fixtures.city(LORVILLE, P4kStarmapFixtures.SYSTEM, "Krt Hurston");

    runs.apply(tree(lorville(NEXT)), false);

    assertHeldForReview(placeId);
  }

  @Test
  void aMatchOfTheCityAlone_movesNoPlaceThatHasAStation_andStaysOneCase() {
    UUID placeId = place(city, gate());

    runs.apply(tree(lorville(NEXT)), false);
    assertHeldForReview(placeId);
    runs.apply(tree(lorville(NEXT)), false);

    assertHeldForReview(placeId);
  }

  @ParameterizedTest
  @ValueSource(strings = {"type", "parent", "position", "name"})
  void aMatchTheCatalogueCannotReadFully_movesNothing(String field) {
    UUID placeId = placeOnCity();
    ObjectNode root = nodes(lorville(NEXT));
    unreadFact(root, NEXT, field);

    runs.apply(withoutStorage(root), false);

    assertThat(objectRepository.findById(placeId).orElseThrow().getP4kUuid()).isEqualTo(OLD);
    assertThat(moves()).isEmpty();
  }

  @Test
  void aNamesakeWithAKeptTypeOfAnotherTable_movesNothing_andOpensOneCase() {
    UUID placeId = placeOnCity();
    ObjectNode moon = P4kStarmapFixtures.object(TWIN, "Moon", LORVILLE, HURSTON);
    runs.apply(tree(lorville(OLD), moon), false);
    ObjectNode root = nodes(lorville(NEXT), moon);
    unread(root, TWIN, "type");

    runs.apply(withoutStorage(root), false);

    assertHeldForReview(placeId);
  }

  @Test
  void aNamesakeWithADanglingParent_movesNothing_andOpensOneCase() {
    UUID placeId = placeOnCity();
    ObjectNode root = nodes(lorville(NEXT), lorville(TWIN));
    object(root, TWIN)
        .putObject("parent")
        .put("guid", DISTRICT.toString())
        .put("status", "dangling");

    runs.apply(withoutStorage(root), false);

    assertHeldForReview(placeId);
  }

  @Test
  void aNamesakeInACycleOfParents_movesNothing_andOpensOneCase() {
    UUID placeId = placeOnCity();

    runs.apply(
        tree(
            lorville(NEXT),
            child(DISTRICT, TWIN),
            P4kStarmapFixtures.object(TWIN, "LandingZone", LORVILLE, DISTRICT)),
        false);

    assertHeldForReview(placeId);
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void anObjectBelowAStoredOneTheCatalogueNoLongerLists_movesNothing_andOpensOneCase(
      boolean theMatchItself) {
    UUID placeId = placeOnCity();
    UUID storedParent = theMatchItself ? HURSTON : null;
    runs.apply(
        tree(
            lorville(OLD),
            P4kStarmapFixtures.object(DISTRICT, "Outpost", "Krt District", storedParent)),
        false);
    ObjectNode below = P4kStarmapFixtures.object(TWIN, "LandingZone", LORVILLE, DISTRICT);

    runs.apply(theMatchItself ? tree(below) : tree(lorville(NEXT), below), false);

    assertHeldForReview(placeId);
  }

  @Test
  void aMatchByTheExactName_isNotDoubtedByALongerName() {
    UUID placeId = placeOnCity();
    ObjectNode root =
        nodes(
            lorville(NEXT),
            P4kStarmapFixtures.object(TWIN, "LandingZone", LORVILLE + " Port", HURSTON));
    unread(root, TWIN, "type");

    runs.apply(withoutStorage(root), false);

    assertThat(objectRepository.findById(placeId).orElseThrow().getP4kUuid()).isEqualTo(NEXT);
  }

  @ParameterizedTest
  @ValueSource(strings = {"id", "text", "missing text"})
  void anObjectWhoseNameTheCatalogueCannotGive_movesNothing_andIsReported(String unread) {
    UUID placeId = placeOnCity();
    ObjectNode root = nodes(lorville(NEXT), lorville(TWIN));
    if ("id".equals(unread)) {
      unread(root, TWIN, "name");
    } else if ("text".equals(unread)) {
      unreadEnglishName(root, TWIN);
    } else {
      object(root, TWIN).put("name", "krt-text-the-tables-lack");
    }

    UUID runId = runs.apply(withoutStorage(root), false).runId();

    assertHeldForReview(placeId);
    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change -> TWIN.equals(change.getGuid()))
        .filteredOn(change -> change.getChangeType() == P4kChangeType.UNKNOWN_VALUE)
        .singleElement()
        .extracting(P4kImportChange::getFieldName)
        .isEqualTo("name");
  }

  @Test
  void aCorrectedName_isNotReportedAsUnreadable_andMovesThePlace() {
    UUID placeId = placeOnCity();
    ObjectNode root = nodes(lorville(NEXT));
    unreadEnglishName(root, NEXT);
    correctionRepository.saveAndFlush(
        P4kTestCorrections.curators(
            P4kKind.STARMAP_OBJECT, NEXT, "name.en", null, '"' + LORVILLE + '"'));

    UUID runId = runs.apply(withoutStorage(root), false).runId();

    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change -> NEXT.equals(change.getGuid()))
        .filteredOn(change -> change.getChangeType() == P4kChangeType.UNKNOWN_VALUE)
        .isEmpty();
    assertThat(objectRepository.findById(placeId).orElseThrow().getP4kUuid()).isEqualTo(NEXT);
  }

  @Test
  void anUnreadableNameOfAnotherTypeOrStarSystem_doesNotHoldThePlaceBack() {
    UUID placeId = placeOnCity();
    UUID farSystem = UUID.fromString("5a000000-0000-4000-8000-000000000037");
    ObjectNode root =
        nodes(
            lorville(NEXT),
            child(DISTRICT, HURSTON),
            P4kStarmapFixtures.object(farSystem, "SolarSystem", "Krt Far System", null),
            P4kStarmapFixtures.object(TWIN, "LandingZone", "Krt Far City", farSystem));
    unread(root, DISTRICT, "name");
    unread(root, TWIN, "name");

    runs.apply(withoutStorage(root), false);

    assertThat(objectRepository.findById(placeId).orElseThrow().getP4kUuid()).isEqualTo(NEXT);
    assertThat(cases()).isEmpty();
  }

  @Test
  void aPreview_reportsNoMoveToAnObjectThatReturns() {
    UUID placeId = placeOnCity();
    runs.apply(partialTree(lorville(NEXT)), false);
    runs.apply(tree(lorville(OLD)), false);
    assertThat(objectRepository.findByP4kUuid(NEXT).orElseThrow().getP4kDeletedAt()).isNotNull();

    assertThat(previewedMoves(tree(lorville(NEXT)))).isZero();

    runs.apply(tree(lorville(NEXT)), false);
    assertHeldForReview(placeId);
  }

  @Test
  void aPreview_reportsNoMove_whenANamesakeGetsItsTypeInTheRun() {
    placeOnCity();
    ObjectNode first = nodes(lorville(OLD), lorville(TWIN));
    unread(first, TWIN, "type");
    runs.apply(withoutStorage(first), false);
    assertThat(objectRepository.findByP4kUuid(TWIN).orElseThrow().getType()).isNull();

    assertThat(previewedMoves(tree(lorville(NEXT), lorville(TWIN)))).isZero();

    runs.apply(tree(lorville(NEXT), lorville(TWIN)), false);
    assertThat(moves()).isEmpty();
  }

  @Test
  void aCityWithoutASuccessor_opensTheStorageCaseOnly() {
    UUID placeId = placeOnCity();

    runs.apply(tree(), false);

    assertThat(linkOf(StarmapPlaceKind.CITY, city.getId())).isEqualTo(placeId);
    assertThat(cases())
        .singleElement()
        .satisfies(c -> {
          assertThat(c.getReason()).isEqualTo(P4kReviewReason.STORAGE_PLACE_OBJECT_GONE);
          assertThat(c.getGuid()).isEqualTo(OLD);
          assertThat(c.getRowId()).isEqualTo(placeId);
        });
  }

  @Test
  void theLossOfAPlacesObject_opensACase_alsoWhenAnAdminKeptThePlaceWithoutPlayerStorage() {
    UUID placeId = placeOnCity();
    runs.apply(P4kTestCatalogues.bytes(nodes(lorville(OLD))), false);
    close(P4kReviewReason.STORAGE_REGISTRATION_GONE, P4kReviewResolution.KEEP);

    runs.apply(tree(), false);

    assertThat(cases())
        .singleElement()
        .satisfies(c -> {
          assertThat(c.getReason()).isEqualTo(P4kReviewReason.STORAGE_PLACE_OBJECT_GONE);
          assertThat(c.getGuid()).isEqualTo(OLD);
          assertThat(c.getRowId()).isEqualTo(placeId);
        });

    close(P4kReviewReason.STORAGE_PLACE_OBJECT_GONE, P4kReviewResolution.KEEP);
    runs.apply(tree(), false);

    assertThat(cases()).as("a kept case is never reopened").isEmpty();
  }

  @Test
  void aPlacesObject_hasTheCaseOfItsPresentStateOnly() {
    placeOnCity();
    byte[] withoutPlayerStorage = P4kTestCatalogues.bytes(nodes(lorville(OLD)));

    runs.apply(tree(), false);
    assertThat(openReasons()).containsExactly(P4kReviewReason.STORAGE_PLACE_OBJECT_GONE);

    runs.apply(withoutPlayerStorage, false);
    assertThat(openReasons()).containsExactly(P4kReviewReason.STORAGE_REGISTRATION_GONE);

    runs.apply(P4kTestCatalogues.bytes(nodes()), false);
    assertThat(openReasons()).containsExactly(P4kReviewReason.STORAGE_PLACE_OBJECT_GONE);

    runs.apply(tree(lorville(OLD)), false);
    assertThat(openReasons())
        .as("a catalogue that does not state the registrations still lists the object")
        .isEmpty();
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
  void anApply_createsNoPlace_forALinkedCityWithAPlayerStorage() {
    long places = locationRepository.count();
    ObjectNode root =
        P4kStorageRows.withInventories(
            nodes(lorville(OLD)),
            P4kStorageRows.inventory(
                P4kStorageRows.slots(P4kStorageRows.slot(OLD, true, true, false)),
                P4kStorageRows.redirects()));

    runs.apply(P4kTestCatalogues.bytes(root), false);

    StarmapObject object = objectRepository.findByP4kUuid(OLD).orElseThrow();
    assertThat(object.getStorageSlots()).isEqualTo(1);
    assertThat(linkOf(StarmapPlaceKind.CITY, city.getId())).isEqualTo(object.getId());
    assertThat(locationRepository.count()).isEqualTo(places);
    assertThat(locationRepository.existsById(object.getId())).isFalse();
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
        .isEqualTo(P4kReviewReason.STORAGE_PLACE_OBJECT_GONE);
  }

  @Test
  void aPartialCatalogue_movesNothing_andOpensNoCase() {
    UUID placeId = placeOnCity();

    runs.apply(partialTree(lorville(NEXT)), false);

    StarmapObject object = objectRepository.findById(placeId).orElseThrow();
    assertThat(object.getP4kUuid()).isEqualTo(OLD);
    assertThat(object.getP4kDeletedAt()).isNull();
    assertThat(moves()).isEmpty();
    assertThat(cases()).isEmpty();
  }

  @Test
  void anObjectWithoutAReadableGuid_movesNothing_andOpensNoCase() {
    UUID placeId = placeOnCity();
    ObjectNode root = nodes(lorville(NEXT), child(DISTRICT, NEXT));
    unread(root, DISTRICT, "guid");

    runs.apply(P4kTestCatalogues.bytes(root), false);

    StarmapObject object = objectRepository.findById(placeId).orElseThrow();
    assertThat(object.getP4kUuid()).isEqualTo(OLD);
    assertThat(object.getP4kDeletedAt()).isNull();
    assertThat(moves()).isEmpty();
    assertThat(cases()).isEmpty();
  }

  @Test
  void aPartialCatalogue_leavesTheOpenLinkCaseOfAPlaceOpen() {
    UUID placeId = placeOnCity();
    runs.apply(tree(lorville(NEXT), lorville(TWIN)), false);

    runs.apply(partialTree(lorville(NEXT), lorville(TWIN)), false);

    assertHeldForReview(placeId);
  }

  @Test
  void aPlaceTheMassGuardHeldBack_staysAReviewCase_afterTheOverride() {
    UUID placeId = placeOnCity();
    runs.apply(shrunk(lorville(NEXT)), false);
    assertHeldForReview(placeId);

    runs.apply(shrunk(lorville(NEXT)), false, true);

    assertHeldForReview(placeId);
  }

  @Test
  void aMoveInARunWithTheMassGuardOverride_countsAsConfirmed() {
    UUID placeId = placeOnCity();
    int shown =
        runs.preview(shrunk(lorville(NEXT))).sweeps().stream()
            .filter(sweep -> sweep.kind() == P4kKind.STARMAP_OBJECT)
            .mapToInt(P4kImportResultDto.Sweep::toStamp)
            .sum();

    UUID runId = runs.apply(shrunk(lorville(NEXT)), false, true).runId();

    assertThat(objectRepository.findById(placeId).orElseThrow().getP4kUuid()).isEqualTo(NEXT);
    assertThat(events(CatalogueAuditEventType.CATALOGUE_P4K_MASS_GUARD_OVERRIDDEN))
        .filteredOn(event -> runId.equals(event.subjectId()))
        .filteredOn(event -> event.details().contains("kind=STARMAP_OBJECT"))
        .singleElement()
        .satisfies(
            event -> assertThat(event.details()).contains("count=" + shown).contains("moved=1"));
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
        .isEqualTo(P4kReviewReason.STORAGE_PLACE_OBJECT_GONE);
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
    UUID placeId = place(city, gate());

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
    return withoutStorage(nodes(objects));
  }

  /**
   * Renders a catalogue that does not state the storage registrations.
   *
   * @param root the catalogue tree
   * @return the plain catalogue JSON
   */
  private static byte @NotNull [] withoutStorage(@NotNull ObjectNode root) {
    return P4kTestCatalogues.bytes(P4kTestCatalogues.withSelection(root, INVENTORIES, "explicit"));
  }

  /**
   * Makes a field of an object unreadable.
   *
   * @param root the catalogue tree
   * @param guid the object
   * @param field the field of its record
   */
  private static void unread(@NotNull ObjectNode root, @NotNull UUID guid, @NotNull String field) {
    object(root, guid).set(field, P4kCells.withState("unreadable"));
  }

  /**
   * Makes the English translation of an object's name unreadable.
   *
   * @param root the catalogue tree
   * @param guid the object
   */
  private static void unreadEnglishName(@NotNull ObjectNode root, @NotNull UUID guid) {
    P4kReducedRecords.row(
            root,
            P4kReducedRecords.PUBLIC_NAMES,
            "id",
            P4kReducedRecords.text(object(root, guid), "name"))
        .putObject("translations")
        .set("en", P4kCells.withState("unreadable"));
  }

  /**
   * Makes a fact an object is matched by unreadable, in its record or its placement.
   *
   * @param root the catalogue tree
   * @param guid the object
   * @param field the field that states the fact
   */
  private static void unreadFact(
      @NotNull ObjectNode root, @NotNull UUID guid, @NotNull String field) {
    if ("position".equals(field)) {
      P4kReducedRecords.row(
              root, P4kReducedRecords.STARMAP_PLACEMENTS, "objectGuid", guid.toString())
          .set(field, P4kCells.withState("unreadable"));
    } else {
      unread(root, guid, field);
    }
  }

  @NotNull
  private static ObjectNode object(@NotNull ObjectNode root, @NotNull UUID guid) {
    return P4kReducedRecords.row(root, P4kReducedRecords.STARMAP_OBJECTS, "guid", guid.toString());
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

  /**
   * Builds a catalogue that lacks the fillers, so the mass guard holds its sweep back.
   *
   * @param object the object beside the system and the planet
   * @return the plain catalogue JSON
   */
  private static byte @NotNull [] shrunk(@NotNull ObjectNode object) {
    return P4kTestCatalogues.bytes(P4kStarmapFixtures.catalogue(system(), hurston(), object));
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
    return lorvilleBelow(guid, HURSTON);
  }

  @NotNull
  private static ObjectNode lorvilleBelow(@NotNull UUID guid, @NotNull UUID parent) {
    return P4kStarmapFixtures.object(guid, "LandingZone", LORVILLE, parent);
  }

  @NotNull
  private static ObjectNode harbour(@NotNull UUID guid) {
    return P4kStarmapFixtures.object(guid, "LandingZone", HARBOUR, HURSTON);
  }

  @NotNull
  private static ObjectNode child(@NotNull UUID guid, @NotNull UUID parent) {
    return P4kStarmapFixtures.object(guid, "Outpost", "Krt Lorville District", parent);
  }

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

  /**
   * Links a second city to a stored object and stores its storage place there.
   *
   * @param second the city
   * @param guid the object's GUID
   * @return the place's id
   */
  @NotNull
  private UUID placeOf(@NotNull City second, @NotNull UUID guid) {
    UUID id = objectRepository.findByP4kUuid(guid).orElseThrow().getId();
    jdbc.update("UPDATE city SET starmap_object_id = ? WHERE id = ?", id, second.getId());
    storagePlace(id, "Krt Second Depot", second, null);
    return id;
  }

  /**
   * Stores a space station of the test city's planet.
   *
   * @return the station
   */
  @NotNull
  private SpaceStation gate() {
    SpaceStation station = new SpaceStation();
    station.setName("Krt Lorville Gate");
    station.setStarSystemName(P4kStarmapFixtures.SYSTEM);
    station.setPlanetName("Krt Hurston");
    station.setIsAvailableLive(true);
    caseGuids.add(
        P4kStarmapLinker.caseGuid(
            StarmapPlaceKind.SPACE_STATION, stationRepository.saveAndFlush(station).getId()));
    return station;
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
    UUID ship = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO ship (id, name, ship_type_id, owner_id, location_id) VALUES (?, 'S', ?, ?, ?)",
        ship,
        shipTypeRepository.saveAndFlush(type).getId(),
        member(),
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
                P4kReviewReason.STORAGE_REGISTRATION_GONE,
                P4kReviewReason.STORAGE_PLACE_OBJECT_GONE))
        .stream()
        .filter(c -> c.getStatus() == P4kReviewStatus.OPEN)
        .filter(c -> caseGuids.contains(c.getGuid()))
        .toList();
  }

  /**
   * Lists the reasons of the open review cases about the test's place.
   *
   * @return the reasons
   */
  @NotNull
  private List<P4kReviewReason> openReasons() {
    return cases().stream().map(P4kReviewCase::getReason).toList();
  }

  /**
   * Closes the only open case about the test's place as an admin does.
   *
   * @param reason the reason the case must have
   * @param resolution the admin's decision
   */
  private void close(@NotNull P4kReviewReason reason, @NotNull P4kReviewResolution resolution) {
    P4kReviewCase open = cases().getFirst();
    assertThat(open.getReason()).isEqualTo(reason);
    open.setStatus(P4kReviewStatus.REVIEWED);
    open.setResolution(resolution);
    open.setResolvedBy(P4kImportRuns.ADMIN);
    open.setResolvedAt(Instant.now());
    caseRepository.saveAndFlush(open);
  }

  /**
   * Reads the test city's link case as the review list hands it to its actions.
   *
   * @param review the case
   * @return the case with what the link actions read of it
   */
  @NotNull
  private static P4kReviewCaseDto source(@NotNull P4kReviewCase review) {
    return new P4kReviewCaseDto(
        Objects.requireNonNull(review.getId()),
        0,
        review.getKind(),
        review.getGuid(),
        review.getReason(),
        review.getStatus(),
        StarmapPlaceKind.CITY.getTable(),
        LORVILLE,
        null,
        null,
        null,
        UUID.randomUUID(),
        UUID.randomUUID(),
        null,
        null,
        null,
        null);
  }

  @NotNull
  private List<AuditEventDto> moves() {
    return events(CatalogueAuditEventType.CATALOGUE_STORAGE_PLACE_GUID_MOVED);
  }

  @NotNull
  private List<AuditEventDto> events(@NotNull CatalogueAuditEventType type) {
    return auditService
        .getEvents(AuditDomain.CATALOGUE, null, null, null, type, null, PageRequest.of(0, 50))
        .getContent();
  }

  private UUID member() {
    User member = new User();
    member.setId(UUID.randomUUID());
    member.setUsername("follow-" + UUID.randomUUID());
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

  /**
   * Counts the moves a preview reports.
   *
   * @param catalogue the plain catalogue JSON
   * @return the storage places that would take a new GUID
   */
  private long previewedMoves(byte @NotNull [] catalogue) {
    return runs.previewWithReport(catalogue).changes().stream()
        .filter(change -> change.getKind() == P4kKind.STARMAP_OBJECT)
        .filter(change -> P4kReportColumns.P4K_UUID.equals(change.getFieldName()))
        .count();
  }

  /**
   * Checks that a place kept its object and that only its city's link case is open.
   *
   * @param placeId the place
   */
  private void assertHeldForReview(@NotNull UUID placeId) {
    assertThat(objectRepository.findById(placeId).orElseThrow().getP4kUuid()).isEqualTo(OLD);
    assertThat(moves()).isEmpty();
    assertThat(cases())
        .singleElement()
        .extracting(P4kReviewCase::getReason)
        .isEqualTo(P4kReviewReason.STARMAP_LINK_PROTECTED);
  }
}
