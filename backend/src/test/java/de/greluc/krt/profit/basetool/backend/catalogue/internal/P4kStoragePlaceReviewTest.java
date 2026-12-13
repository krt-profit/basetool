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
import de.greluc.krt.profit.basetool.backend.audit.api.AuditEventType;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditService;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.City;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CityRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SpaceStation;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SpaceStationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * An APPLY that states the storage registrations completely opens a review case for the starmap
 * object an offered storage place sits on, directly or through its city or space station, once the
 * game no longer offers players storage there, closes it once the storage is back, and leaves it to
 * a run that does not state them; the admin keeps the places or hides them (REQ-P4K-088).
 */
@SpringBootTest
@Transactional
class P4kStoragePlaceReviewTest {

  /** The dataset of the registrations. */
  private static final String INVENTORIES = "placements.locationInventories";

  /** The admin who resolves the cases of these tests. */
  private static final UUID ADMIN = UUID.fromString("00000000-0000-0000-0000-00000000a4d3");

  /** The UEX id of the city these tests link to the rest stop. */
  private static final int CITY_UEX_ID = 940_871;

  /** The UEX id of the space station these tests link to the rest stop. */
  private static final int STATION_UEX_ID = 940_872;

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private P4kReviewCaseRepository caseRepository;
  @Autowired private P4kReviewService reviewService;
  @Autowired private P4kReviewWorkspaceService workspace;
  @Autowired private StarmapObjectRepository objectRepository;
  @Autowired private LocationRepository locationRepository;
  @Autowired private CityRepository cityRepository;
  @Autowired private SpaceStationRepository stationRepository;
  @Autowired private AuditService auditService;
  @Autowired private JdbcTemplate jdbc;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  /**
   * Builds the reduced fixture with the rest stop registered by one slot.
   *
   * @param visibleToPlayer the slot's flag
   * @param impoundLocation the slot's flag
   * @return the plain catalogue JSON
   */
  private static byte @NotNull [] restStopRegistered(
      boolean visibleToPlayer, boolean impoundLocation) {
    return P4kTestCatalogues.bytes(
        P4kStorageRows.withInventories(
            P4kTestCatalogues.reducedTree(),
            P4kStorageRows.inventory(
                P4kStorageRows.slots(
                    P4kStorageRows.slot(
                        P4kStorageRows.REST_STOP, visibleToPlayer, true, impoundLocation)),
                P4kStorageRows.redirects())));
  }

  /**
   * Builds the reduced fixture that states the registrations completely and lists none.
   *
   * @return the plain catalogue JSON
   */
  private static byte @NotNull [] noRegistration() {
    return P4kTestCatalogues.bytes(P4kTestCatalogues.reducedTree());
  }

  /**
   * Builds the reduced fixture whose star redirects its storage to the rest stop, which registers
   * none of its own.
   *
   * @return the plain catalogue JSON
   */
  private static byte @NotNull [] starRedirected() {
    return P4kTestCatalogues.bytes(
        P4kStorageRows.withInventories(
            P4kTestCatalogues.reducedTree(),
            P4kStorageRows.inventory(
                P4kStorageRows.slots(),
                P4kStorageRows.redirects(
                    P4kStorageRows.redirect(P4kStorageRows.PYRO_STAR, P4kStorageRows.REST_STOP)))));
  }

  @Test
  void aPlaceWhoseRegistrationIsGone_opensOneCase_untilTheRegistrationComesBack() {
    runs.apply(restStopRegistered(true, false), true);
    place("Storage Review Rest Stop");

    assertThat(storageCase(P4kStorageRows.REST_STOP)).isEmpty();

    UUID runId = runs.apply(noRegistration(), true).runId();

    P4kReviewCase opened = storageCase(P4kStorageRows.REST_STOP).orElseThrow();
    assertThat(opened.getStatus()).isEqualTo(P4kReviewStatus.OPEN);
    assertThat(opened.getRowId()).isEqualTo(object(P4kStorageRows.REST_STOP).getId());
    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change -> change.getChangeType() == P4kChangeType.REVIEW)
        .filteredOn(change -> P4kStorageRows.REST_STOP.equals(change.getGuid()))
        .singleElement()
        .satisfies(change -> {
          assertThat(change.getFieldName())
              .isEqualTo(P4kReviewReason.STORAGE_REGISTRATION_GONE.name());
          assertThat(change.getNameEn()).isEqualTo("Storage Review Rest Stop");
          assertThat(change.getClassName()).isEqualTo("RR_P5_L2");
        });

    runs.apply(restStopRegistered(true, false), true);

    P4kReviewCase settled = storageCase(P4kStorageRows.REST_STOP).orElseThrow();
    assertThat(settled.getStatus()).isEqualTo(P4kReviewStatus.REVIEWED);
    assertThat(settled.getResolution()).isEqualTo(P4kReviewResolution.RESOLVED);
  }

  @Test
  void aStorageHiddenFromPlayers_orAnImpound_opensTheCase() {
    runs.apply(restStopRegistered(true, false), true);
    place("Storage Review Rest Stop");

    runs.apply(restStopRegistered(false, false), true);
    assertThat(storageCase(P4kStorageRows.REST_STOP))
        .get()
        .extracting(P4kReviewCase::getStatus)
        .isEqualTo(P4kReviewStatus.OPEN);

    runs.apply(restStopRegistered(true, false), true);
    assertThat(storageCase(P4kStorageRows.REST_STOP))
        .get()
        .extracting(P4kReviewCase::getResolution)
        .isEqualTo(P4kReviewResolution.RESOLVED);

    runs.apply(restStopRegistered(true, true), true);
    assertThat(storageCase(P4kStorageRows.REST_STOP))
        .get()
        .extracting(P4kReviewCase::getStatus)
        .isEqualTo(P4kReviewStatus.OPEN);
  }

  @Test
  void aPlaceOnAnObjectWhoseStorageARedirectHandsOn_opensNoCase() {
    runs.apply(starRedirected(), true);
    Location place = new Location();
    place.setName("Storage Review Star");
    place.setStarmapObjectId(object(P4kStorageRows.PYRO_STAR).getId());
    locationRepository.saveAndFlush(place);

    runs.apply(starRedirected(), true);

    assertThat(storageCase(P4kStorageRows.PYRO_STAR)).isEmpty();
  }

  @Test
  void aHiddenPlace_opensNoCase() {
    runs.apply(restStopRegistered(true, false), true);
    Location place = place("Storage Review Rest Stop");
    place.setHidden(true);
    locationRepository.saveAndFlush(place);

    runs.apply(noRegistration(), true);

    assertThat(storageCase(P4kStorageRows.REST_STOP)).isEmpty();
  }

  @Test
  void thePlacesOfACityAndASpaceStationLinkedToTheObject_shareOneCase() {
    runs.apply(restStopRegistered(true, false), true);
    UUID restStop = object(P4kStorageRows.REST_STOP).getId();
    City city = new City();
    city.setIdCity(CITY_UEX_ID);
    city.setName("Storage Review City");
    city.setHasRefineryTerminal(false);
    city = cityRepository.saveAndFlush(city);
    SpaceStation station = new SpaceStation();
    station.setIdSpaceStation(STATION_UEX_ID);
    station.setName("Storage Review Station");
    station = stationRepository.saveAndFlush(station);
    jdbc.update(
        "UPDATE city SET starmap_object_id = ?, starmap_link_manual = true WHERE id = ?",
        restStop,
        city.getId());
    jdbc.update(
        "UPDATE space_station SET starmap_object_id = ?, starmap_link_manual = true WHERE id = ?",
        restStop,
        station.getId());
    Location onCity = new Location();
    onCity.setName("Storage Review City Place");
    onCity.setCity(city);
    Location onStation = new Location();
    onStation.setName("Storage Review Station Place");
    onStation.setSpaceStation(station);
    locationRepository.saveAllAndFlush(List.of(onCity, onStation));

    UUID runId = runs.apply(noRegistration(), true).runId();

    assertThat(storageCase(P4kStorageRows.REST_STOP)).isPresent();
    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change -> change.getChangeType() == P4kChangeType.REVIEW)
        .filteredOn(change -> P4kStorageRows.REST_STOP.equals(change.getGuid()))
        .singleElement()
        .extracting(P4kImportChange::getNameEn)
        .isEqualTo("Storage Review City Place, Storage Review Station Place");
  }

  @Test
  void anObjectAMissingStarmapObjectStoresAPlaceOn_opensTheCase() {
    runs.apply(restStopRegistered(true, false), true);
    UUID gone = UUID.fromString("5f0a0000-0000-4000-8000-00000000d087");
    UUID goneId = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO starmap_object (id, p4k_uuid, class_name, version) VALUES (?, ?, ?, 0)",
        goneId,
        gone,
        "Storage_Review_Gone");
    Location place = new Location();
    place.setName("Storage Review Gone Place");
    place.setStarmapObjectId(goneId);
    locationRepository.saveAndFlush(place);

    runs.apply(restStopRegistered(true, false), true);

    assertThat(storageCase(gone))
        .get()
        .satisfies(c -> {
          assertThat(c.getStatus()).isEqualTo(P4kReviewStatus.OPEN);
          assertThat(c.getRowId()).isEqualTo(goneId);
        });
  }

  @Test
  void aRunThatDoesNotStateTheRegistrations_opensNoCase_andLeavesAnOpenOne() {
    runs.apply(restStopRegistered(true, false), true);
    place("Storage Review Rest Stop");

    runs.apply(
        P4kTestCatalogues.bytes(
            P4kTestCatalogues.withSelection(
                P4kTestCatalogues.reducedTree(), INVENTORIES, "explicit")),
        true);
    assertThat(storageCase(P4kStorageRows.REST_STOP)).isEmpty();

    runs.apply(noRegistration(), true);
    runs.apply(
        P4kTestCatalogues.bytes(
            P4kTestCatalogues.withSelection(
                P4kTestCatalogues.reducedTree(), INVENTORIES, "explicit")),
        true);

    assertThat(storageCase(P4kStorageRows.REST_STOP))
        .get()
        .extracting(P4kReviewCase::getStatus)
        .isEqualTo(P4kReviewStatus.OPEN);
  }

  @Test
  void hiding_hidesThePlaceNotTheObject_andAuditsBoth() {
    runs.apply(restStopRegistered(true, false), true);
    Location place = place("Storage Review Rest Stop");
    runs.apply(noRegistration(), true);
    P4kReviewCase open = storageCase(P4kStorageRows.REST_STOP).orElseThrow();

    reviewService.resolve(
        open.getId(), P4kReviewResolution.HIDE, null, null, open.getVersion(), ADMIN);

    assertThat(locationRepository.findById(place.getId()).orElseThrow().getHidden()).isTrue();
    assertThat(object(P4kStorageRows.REST_STOP).getP4kHiddenAt()).isNull();
    assertThat(events(CatalogueAuditEventType.CATALOGUE_P4K_REVIEW_HIDDEN))
        .filteredOn(event -> open.getId().equals(event.subjectId()))
        .singleElement()
        .satisfies(event ->
            assertThat(event.details())
                .contains("reason=STORAGE_REGISTRATION_GONE")
                .contains("placesHidden=1"));
    assertThat(events(CatalogueAuditEventType.CATALOGUE_LOCATION_UPDATED))
        .filteredOn(event -> place.getId().equals(event.subjectId()))
        .singleElement()
        .satisfies(event -> assertThat(event.details()).contains("hidden"));
  }

  @Test
  void theWorkspace_offersNoProposal_butTheObjectsStarmapPath_andAsksForADecision() {
    runs.apply(restStopRegistered(true, false), true);
    place("Storage Review Rest Stop");
    runs.apply(noRegistration(), true);
    P4kReviewCase open = storageCase(P4kStorageRows.REST_STOP).orElseThrow();

    P4kReviewOptions options = workspace.detail(open.getId()).options();

    assertThat(options.readiness()).isEqualTo(P4kReviewReadiness.CHECK_REQUIRED);
    assertThat(options.candidates()).isEmpty();
    assertThat(options.contextPath())
        .endsWith(P4kStarmapTree.objectLabel(object(P4kStorageRows.REST_STOP)));
    assertThat(
            workspace
                .groups(
                    P4kKind.STARMAP_OBJECT,
                    P4kReviewReason.STORAGE_REGISTRATION_GONE,
                    null,
                    PageRequest.of(0, 50))
                .getContent())
        .filteredOn(group -> group.representative().id().equals(open.getId()))
        .singleElement()
        .extracting(P4kReviewGroupDto::readiness)
        .isEqualTo(P4kReviewReadiness.CHECK_REQUIRED);
  }

  @Test
  void keeping_leavesThePlaceOffered_andTheNextApplyDoesNotReopenTheCase() {
    runs.apply(restStopRegistered(true, false), true);
    Location place = place("Storage Review Rest Stop");
    runs.apply(noRegistration(), true);
    P4kReviewCase open = storageCase(P4kStorageRows.REST_STOP).orElseThrow();

    reviewService.resolve(
        open.getId(), P4kReviewResolution.KEEP, null, null, open.getVersion(), ADMIN);
    runs.apply(noRegistration(), true);

    assertThat(locationRepository.findById(place.getId()).orElseThrow().getHidden()).isFalse();
    assertThat(storageCase(P4kStorageRows.REST_STOP))
        .get()
        .extracting(P4kReviewCase::getResolution)
        .isEqualTo(P4kReviewResolution.KEEP);
  }

  /**
   * Stores an offered storage place on the rest stop.
   *
   * @param name the curated name
   * @return the stored place
   */
  @NotNull
  private Location place(@NotNull String name) {
    Location place = new Location();
    place.setName(name);
    place.setStarmapObjectId(object(P4kStorageRows.REST_STOP).getId());
    return locationRepository.saveAndFlush(place);
  }

  @NotNull
  private StarmapObject object(@NotNull UUID guid) {
    return objectRepository.findByP4kUuid(guid).orElseThrow();
  }

  @NotNull
  private Optional<P4kReviewCase> storageCase(@NotNull UUID guid) {
    return caseRepository.findByKindAndGuidAndReason(
        P4kKind.STARMAP_OBJECT, guid, P4kReviewReason.STORAGE_REGISTRATION_GONE);
  }

  @NotNull
  private List<AuditEventDto> events(@NotNull AuditEventType type) {
    return auditService
        .getEvents(AuditDomain.CATALOGUE, null, null, null, type, null, PageRequest.of(0, 50))
        .getContent();
  }
}
