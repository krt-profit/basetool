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

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDomain;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditService;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.City;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CityRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SpaceStation;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SpaceStationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.StoragePlaceCreateRequest;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.kernel.ConstraintViolations;
import de.greluc.krt.profit.basetool.backend.kernel.DuplicateEntityException;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.MessageSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ObjectNode;

/**
 * A storage place sits on a visible starmap object an admin picks or on a hidden one through its
 * open proposal, takes over the city and the space station that link to the object, and carries the
 * P4K names of its object and the UEX name of its city (REQ-P4K-036, REQ-P4K-037, REQ-P4K-086).
 */
@SpringBootTest
@Transactional
class LocationStarmapNodeTest {

  private static final UUID SYSTEM = UUID.fromString("5a000000-0000-4000-8000-000000000031");
  private static final UUID PLANET = UUID.fromString("5a000000-0000-4000-8000-000000000032");
  private static final UUID OUTPOST = UUID.fromString("5a000000-0000-4000-8000-000000000033");
  private static final UUID HIDDEN = UUID.fromString("5a000000-0000-4000-8000-000000000034");
  private static final UUID CITY = UUID.fromString("5a000000-0000-4000-8000-000000000035");

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private StarmapObjectRepository objectRepository;
  @Autowired private StarSystemRepository starSystemRepository;
  @Autowired private PlanetRepository planetRepository;
  @Autowired private CityRepository cityRepository;
  @Autowired private SpaceStationRepository spaceStationRepository;
  @Autowired private StarmapPlaceRows placeRows;
  @Autowired private LocationService locationService;
  @Autowired private LocationRepository locationRepository;
  @Autowired private AuditService auditService;
  @Autowired private MessageSource messageSource;

  private P4kStarmapFixtures fixtures;

  @BeforeEach
  void setUp() {
    fixtures = new P4kStarmapFixtures(starSystemRepository, planetRepository, cityRepository);
    fixtures.starSystem(P4kStarmapFixtures.SYSTEM, true);
    fixtures.planet("Krt Daymar", P4kStarmapFixtures.SYSTEM);
    ObjectNode hidden = P4kStarmapFixtures.object(HIDDEN, "Outpost", "Krt Secret Base", PLANET);
    hidden.put("hideInStarmap", true);
    new P4kImportRuns(service, jobRepository)
        .apply(
            P4kTestCatalogues.bytes(
                P4kStarmapFixtures.catalogue(
                    P4kStarmapFixtures.object(
                        SYSTEM, "SolarSystem", P4kStarmapFixtures.SYSTEM, null),
                    P4kStarmapFixtures.object(PLANET, "Planet", "Krt Daymar", SYSTEM),
                    P4kStarmapFixtures.object(OUTPOST, "Outpost", "Krt Shubin Mine", PLANET),
                    P4kStarmapFixtures.object(CITY, "LandingZone", "Krt Daymar City", PLANET),
                    hidden)),
            false);
  }

  private StoragePlaceCreateRequest onNode(UUID guid, String name) {
    return P4kStarmapFixtures.placeOn(objectRepository.findByP4kUuid(guid).orElseThrow(), name);
  }

  @Test
  void aNewStoragePlace_takesTheIdOfItsStarmapObject_auditedOnce() {
    UUID objectId = objectRepository.findByP4kUuid(OUTPOST).orElseThrow().getId();

    Location saved = locationService.createLocation(onNode(OUTPOST, "Krt Mine Depot"));

    assertThat(saved.getId()).isEqualTo(objectId);
    assertThat(locationRepository.findById(objectId)).isPresent();
    assertThat(locationService.getLocation(objectId).starmapObjectId()).isEqualTo(objectId);
    assertThat(
            auditService
                .getEvents(
                    AuditDomain.CATALOGUE,
                    null,
                    null,
                    null,
                    CatalogueAuditEventType.CATALOGUE_STORAGE_PLACE_CREATED,
                    null,
                    PageRequest.of(0, 50))
                .getContent())
        .filteredOn(e -> saved.getId().equals(e.subjectId()))
        .hasSize(1);
  }

  @Test
  void aHiddenObjectWithoutAProposal_isRefused() {
    assertThatThrownBy(() -> locationService.createLocation(onNode(HIDDEN, "Krt Secret Depot")))
        .isInstanceOf(BadRequestException.class);
  }

  @Test
  void anObjectWhoseIdStandsForAnotherOneByNow_takesNoPlace() {
    UUID objectId = objectRepository.findByP4kUuid(OUTPOST).orElseThrow().getId();

    assertThatThrownBy(() ->
            locationService.createLocation(
                new StoragePlaceCreateRequest(
                    "Krt Mine Depot", null, false, false, objectId, HIDDEN)))
        .isInstanceOf(BusinessConflictException.class);

    assertThat(locationRepository.existsById(objectId)).isFalse();
  }

  @Test
  void aHiddenObjectWithAnOpenProposal_takesAStoragePlace_andStaysHidden() {
    StarmapObject hidden = objectRepository.findByP4kUuid(HIDDEN).orElseThrow();
    hidden.setStorageSlots(1);
    hidden.setStorageVisibleToPlayer(true);
    objectRepository.saveAndFlush(hidden);

    Location saved = locationService.createLocation(onNode(HIDDEN, "Krt Secret Depot"));

    assertThat(saved.getId()).isEqualTo(hidden.getId());
    assertThat(objectRepository.findById(hidden.getId()).orElseThrow().getVisibilityOverride())
        .isNull();
    assertThatThrownBy(() -> locationService.createLocation(onNode(HIDDEN, "Krt Secret Depot 2")))
        .isInstanceOf(BadRequestException.class);
  }

  @Test
  void aSecondStoragePlaceOnTheSameObject_isRefused() {
    locationService.createLocation(onNode(OUTPOST, "Krt Mine Depot"));

    assertThatThrownBy(() -> locationService.createLocation(onNode(OUTPOST, "Krt Mine Depot 2")))
        .isInstanceOf(BusinessConflictException.class);
  }

  @Test
  void aTakenName_isTheOnlyDuplicate_andSaysSoInTheReadersLanguage() {
    Location taken = locationService.createLocation(onNode(OUTPOST, "Krt Mine Depot"));
    Location other = locationService.createLocation(onNode(CITY, "Krt City Depot"));

    assertThatThrownBy(() -> locationService.createLocation(onNode(PLANET, "krt mine depot")))
        .isInstanceOf(DuplicateEntityException.class)
        .hasMessage("error.location.name.duplicate");
    LocationDto renamed =
        new LocationDto(
            other.getId(),
            taken.getName(),
            null,
            false,
            false,
            other.getVersion(),
            null,
            null,
            null,
            null);
    assertThatThrownBy(() -> locationService.updateLocation(other.getId(), renamed))
        .isInstanceOf(DuplicateEntityException.class)
        .hasMessage("error.location.name.duplicate");
    assertThat(messageSource.getMessage("error.location.name.duplicate", null, Locale.GERMAN))
        .isEqualTo("Ein Lagerort mit diesem Namen existiert bereits.");
    assertThat(messageSource.getMessage("error.location.name.duplicate", null, Locale.ENGLISH))
        .isEqualTo("A storage place with this name already exists.");
  }

  @Test
  void aNameTakenPastTheCheck_isRefusedByTheConstraintTheServiceKnows() {
    locationService.createLocation(onNode(OUTPOST, "Krt Mine Depot"));
    Location racing = new Location();
    racing.setId(objectRepository.findByP4kUuid(CITY).orElseThrow().getId());
    racing.setName("Krt Mine Depot");

    assertThatThrownBy(() -> locationRepository.saveAndFlush(racing))
        .isInstanceOfSatisfying(
            DataIntegrityViolationException.class,
            failure ->
                assertThat(ConstraintViolations.isOf(failure, LocationService.UNIQUE_NAME))
                    .isTrue());
  }

  @Test
  void aPlaceOnACitysObject_takesOverTheCityAndItsStation_soItsRefineryIsOffered() {
    StarmapObject object = objectRepository.findByP4kUuid(CITY).orElseThrow();
    City offline = fixtures.city("Krt Old City", P4kStarmapFixtures.SYSTEM, "Krt Daymar");
    offline.setIdCity(1);
    City live = fixtures.city("Krt New City", P4kStarmapFixtures.SYSTEM, "Krt Daymar");
    live.setIdCity(2);
    live.setIsAvailableLive(true);
    live.setHasRefineryTerminal(true);
    cityRepository.saveAllAndFlush(List.of(offline, live));
    SpaceStation station = new SpaceStation();
    station.setName("Krt New City Port");
    spaceStationRepository.saveAndFlush(station);
    link(StarmapPlaceKind.CITY, offline.getId(), object);
    link(StarmapPlaceKind.CITY, live.getId(), object);
    link(StarmapPlaceKind.SPACE_STATION, station.getId(), object);

    Location saved = locationService.createLocation(onNode(CITY, "Krt City Depot"));

    assertThat(saved.getCity().getId()).isEqualTo(live.getId());
    assertThat(saved.getSpaceStation().getId()).isEqualTo(station.getId());
    assertThat(locationRepository.findLocationsWithRefinery())
        .extracting(Location::getId)
        .contains(saved.getId());
    assertThat(locationService.getLocation(saved.getId()).uexName()).isEqualTo("Krt New City");
  }

  private void link(StarmapPlaceKind kind, UUID row, StarmapObject object) {
    assertThat(placeRows.manualLink(kind, row, object.getId(), true, null, false)).isTrue();
  }

  @Test
  void aLinkedCitysPlace_carriesTheP4kNames_whileItsCuratedNameStays() {
    City city = fixtures.city("Krt Daymar City", P4kStarmapFixtures.SYSTEM, "Krt Daymar");
    Location place = new Location();
    place.setId(objectRepository.findByP4kUuid(CITY).orElseThrow().getId());
    place.setName("Daymar City (curated)");
    place.setCity(city);
    locationRepository.save(place);
    new P4kImportRuns(service, jobRepository)
        .apply(
            P4kTestCatalogues.bytes(
                P4kStarmapFixtures.catalogue(
                    P4kStarmapFixtures.object(
                        SYSTEM, "SolarSystem", P4kStarmapFixtures.SYSTEM, null),
                    P4kStarmapFixtures.object(PLANET, "Planet", "Krt Daymar", SYSTEM),
                    P4kStarmapFixtures.object(CITY, "LandingZone", "Krt Daymar City", PLANET))),
            false);

    LocationDto dto = locationService.getLocation(place.getId());

    assertThat(dto.name()).isEqualTo("Daymar City (curated)");
    assertThat(dto.p4kName()).isEqualTo("Krt Daymar City");
    assertThat(dto.p4kNameDe()).isEqualTo("Krt Daymar City (DE)");
  }
}
