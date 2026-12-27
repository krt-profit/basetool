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

package de.greluc.krt.profit.basetool.backend.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationMapper;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationReferenceDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationUsage;
import de.greluc.krt.profit.basetool.backend.catalogue.api.StoragePlaceCreateRequest;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.CatalogueChange;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.LocationService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapObject;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapObjectLocks;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapObjectRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapStorageProposals;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapVisibility;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.UexStoragePlaceRows;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.kernel.DuplicateEntityException;
import de.greluc.krt.profit.basetool.backend.kernel.EntityInUseException;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

@ExtendWith(MockitoExtension.class)
class LocationServiceTest {

  @Mock private LocationRepository locationRepository;

  @Mock private LocationMapper locationMapper;

  @Mock private LocationUsage shipUsage;

  @Mock private LocationUsage orderUsage;

  @Mock private AuditRecorder auditRecorder;

  @Mock private StarmapObjectRepository starmapObjectRepository;

  @Mock private StarmapVisibility starmapVisibility;

  @Mock private UexStoragePlaceRows uexStoragePlaceRows;
  @Mock private StarmapStorageProposals storageProposals;
  @Mock private CatalogueChange catalogueChange;

  private LocationService locationService;

  @BeforeEach
  void setUp() {
    locationService =
        new LocationService(
            locationRepository,
            locationMapper,
            List.of(orderUsage, shipUsage),
            auditRecorder,
            starmapObjectRepository,
            new StarmapObjectLocks(starmapObjectRepository),
            starmapVisibility,
            uexStoragePlaceRows,
            storageProposals,
            catalogueChange);
  }

  @Test
  void createLocation_OnAVisibleStarmapObject_ShouldSave() {
    StarmapObject node = new StarmapObject();
    node.setId(UUID.randomUUID());
    node.setP4kUuid(UUID.randomUUID());
    node.setHideInStarmap(false);
    node.setStarSystem("stanton");
    node.setPositionX(1.0);
    node.setPositionY(2.0);
    node.setPositionZ(3.0);
    StoragePlaceCreateRequest request = placeOn(node, "Port Olisar");
    when(locationMapper.toNewEntity(request)).thenReturn(entityOf(request));

    when(locationRepository.existsByNameIgnoreCase("Port Olisar")).thenReturn(false);
    when(starmapObjectRepository.lockByIdIn(List.of(node.getId()))).thenReturn(List.of(node));
    when(starmapVisibility.liveSystems()).thenReturn(Set.of("stanton"));
    when(locationRepository.saveAndFlush(any(Location.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    Location savedLocation = locationService.createLocation(request);

    assertNotNull(savedLocation);
    assertEquals("Port Olisar", savedLocation.getName());
    verify(locationRepository, times(1)).saveAndFlush(savedLocation);
    verify(catalogueChange).starmapChanged();
  }

  @Test
  void createLocation_OnAHiddenObjectWithAnOpenProposal_ShouldSave() {
    StarmapObject node = hiddenNode();
    StoragePlaceCreateRequest request = placeOn(node, "Onyx Depot");
    when(locationMapper.toNewEntity(request)).thenReturn(entityOf(request));

    when(starmapObjectRepository.lockByIdIn(List.of(node.getId()))).thenReturn(List.of(node));
    when(starmapVisibility.liveSystems()).thenReturn(Set.of("stanton"));
    when(storageProposals.isOpen(node)).thenReturn(true);
    when(locationRepository.saveAndFlush(any(Location.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    assertEquals("Onyx Depot", locationService.createLocation(request).getName());
    verify(locationRepository).saveAndFlush(any(Location.class));
  }

  @Test
  void createLocation_OnAHiddenObjectWithoutAProposal_ShouldBeRefused() {
    StarmapObject node = hiddenNode();
    StoragePlaceCreateRequest request = placeOn(node, "Hidden Depot");

    when(starmapObjectRepository.lockByIdIn(List.of(node.getId()))).thenReturn(List.of(node));
    when(starmapVisibility.liveSystems()).thenReturn(Set.of("stanton"));
    when(storageProposals.isOpen(node)).thenReturn(false);

    assertThrows(BadRequestException.class, () -> locationService.createLocation(request));
    verify(locationRepository, never()).saveAndFlush(any(Location.class));
  }

  @Test
  void createLocation_OnAnIdThatStandsForAnotherObjectByNow_ShouldBeAConflict() {
    StarmapObject node = hiddenNode();
    StoragePlaceCreateRequest request =
        new StoragePlaceCreateRequest(
            "Moved Depot", null, false, false, node.getId(), UUID.randomUUID());
    when(starmapObjectRepository.lockByIdIn(List.of(node.getId()))).thenReturn(List.of(node));

    assertThrows(BusinessConflictException.class, () -> locationService.createLocation(request));
    verify(locationRepository, never()).saveAndFlush(any(Location.class));
  }

  @Test
  void createLocation_DuplicateName_ShouldThrowException() {
    StoragePlaceCreateRequest request = placeOn(hiddenNode(), "Dupe");

    when(locationRepository.existsByNameIgnoreCase("Dupe")).thenReturn(true);

    assertThrows(DuplicateEntityException.class, () -> locationService.createLocation(request));
  }

  @Test
  void createLocation_NameTakenAtTheSameMoment_ShouldBeTheSameDuplicate() {
    StarmapObject node = hiddenNode();
    StoragePlaceCreateRequest request = placeOn(node, "Raced");
    when(locationMapper.toNewEntity(request)).thenReturn(entityOf(request));
    when(starmapObjectRepository.lockByIdIn(List.of(node.getId()))).thenReturn(List.of(node));
    when(starmapVisibility.liveSystems()).thenReturn(Set.of("stanton"));
    when(storageProposals.isOpen(node)).thenReturn(true);
    when(locationRepository.saveAndFlush(any(Location.class)))
        .thenThrow(violationOf("location_name_key"));

    DuplicateEntityException refused =
        assertThrows(DuplicateEntityException.class, () -> locationService.createLocation(request));

    assertEquals("error.location.name.duplicate", refused.getMessage());
    verifyNoInteractions(auditRecorder, catalogueChange);
  }

  @Test
  void updateLocation_NameTakenAtTheSameMoment_ShouldBeTheSameDuplicate() {
    Location location = new Location();
    location.setId(UUID.randomUUID());
    location.setName("Before");
    LocationDto renamed =
        new LocationDto(
            location.getId(), "Raced", null, false, false, null, null, null, null, null);
    when(locationRepository.findById(location.getId())).thenReturn(Optional.of(location));
    when(locationRepository.saveAndFlush(location))
        .thenThrow(violationOf("location_name_key"))
        .thenThrow(violationOf("fk_location_starmap_object"));

    assertThrows(
        DuplicateEntityException.class,
        () -> locationService.updateLocation(location.getId(), renamed));
    assertThrows(
        DataIntegrityViolationException.class,
        () -> locationService.updateLocation(location.getId(), renamed));
  }

  private static DataIntegrityViolationException violationOf(String constraint) {
    return new DataIntegrityViolationException(
        "refused",
        new ConstraintViolationException("refused", new SQLException("refused"), constraint));
  }

  @Test
  void deleteLocation_WhenInUseByShips_ShouldThrowException() {
    UUID locId = UUID.randomUUID();
    when(shipUsage.position()).thenReturn(10);
    when(orderUsage.position()).thenReturn(20);
    when(shipUsage.users()).thenReturn("ships");
    when(shipUsage.isUsed(locId)).thenReturn(true);

    EntityInUseException thrown =
        assertThrows(EntityInUseException.class, () -> locationService.deleteLocation(locId));

    assertEquals(
        "Cannot delete location: It is currently used by one or more ships.", thrown.getMessage());
    verifyNoInteractions(catalogueChange);
    verify(orderUsage, never()).isUsed(any(UUID.class));
    verify(locationRepository, never()).delete(any(Location.class));
  }

  @Test
  void deleteLocation_WhenInUseByRefineryOrders_ShouldThrowException() {
    UUID locId = UUID.randomUUID();
    when(shipUsage.position()).thenReturn(10);
    when(orderUsage.position()).thenReturn(20);
    when(shipUsage.isUsed(locId)).thenReturn(false);
    when(orderUsage.users()).thenReturn("refinery orders");
    when(orderUsage.isUsed(locId)).thenReturn(true);

    EntityInUseException thrown =
        assertThrows(EntityInUseException.class, () -> locationService.deleteLocation(locId));

    assertEquals(
        "Cannot delete location: It is currently used by one or more refinery orders.",
        thrown.getMessage());
    verify(locationRepository, never()).delete(any(Location.class));
  }

  @Test
  void deleteLocation_WhenUnused_DeletesTheLocationAfterAskingEveryUsage() {
    UUID locId = UUID.randomUUID();
    Location location = new Location();
    location.setId(locId);
    when(shipUsage.position()).thenReturn(10);
    when(orderUsage.position()).thenReturn(20);
    when(shipUsage.isUsed(locId)).thenReturn(false);
    when(orderUsage.isUsed(locId)).thenReturn(false);
    when(locationRepository.findById(locId)).thenReturn(Optional.of(location));

    locationService.deleteLocation(locId);

    verify(shipUsage).isUsed(locId);
    verify(orderUsage).isUsed(locId);
    verify(locationRepository).delete(location);
    verify(catalogueChange).starmapChanged();
  }

  @Test
  void findAllReference_returnsTheCompleteUnboundedProjection() {
    LocationReferenceDto ref = new LocationReferenceDto(UUID.randomUUID(), "Port Olisar");
    when(locationRepository.findAllReference()).thenReturn(List.of(ref));

    List<LocationReferenceDto> result = locationService.findAllReference();

    assertEquals(List.of(ref), result);
    verify(locationRepository, times(1)).findAllReference();
  }

  @Test
  void searchReference_escapesLikeMetacharactersAndPagesTheRepositoryQuery() {
    LocationReferenceDto ref = new LocationReferenceDto(UUID.randomUUID(), "Area 18 100%");
    PageRequest pageable = PageRequest.of(0, 25);
    when(locationRepository.searchReference("100\\%", pageable))
        .thenReturn(new PageImpl<>(List.of(ref)));

    Page<LocationReferenceDto> result = locationService.searchReference("100%", pageable);

    assertEquals(List.of(ref), result.getContent());
    verify(locationRepository, times(1)).searchReference("100\\%", pageable);
  }

  @Test
  void searchReference_passesNullThroughAsTheNoFilterMarker() {
    PageRequest pageable = PageRequest.of(0, 25);
    when(locationRepository.searchReference(null, pageable)).thenReturn(new PageImpl<>(List.of()));

    locationService.searchReference(null, pageable);

    verify(locationRepository, times(1)).searchReference(null, pageable);
  }

  @Test
  void getHomeLocations_mapsTheCuratedDescendingQueryToReadModels() {
    Location orison = new Location();
    orison.setName("Orison");
    Location lorville = new Location();
    lorville.setName("Lorville");
    LocationDto orisonDto =
        new LocationDto(UUID.randomUUID(), "Orison", null, false, true, 0L, null, null, null, null);
    LocationDto lorvilleDto =
        new LocationDto(
            UUID.randomUUID(), "Lorville", null, false, true, 0L, null, null, null, null);
    when(locationRepository.findByHomeLocationTrueAndHiddenFalseOrderByNameDesc())
        .thenReturn(List.of(orison, lorville));
    when(locationMapper.toDto(orison)).thenReturn(orisonDto);
    when(locationMapper.toDto(lorville)).thenReturn(lorvilleDto);

    assertEquals(List.of(orisonDto, lorvilleDto), locationService.getHomeLocations());
    verify(locationRepository, times(1)).findByHomeLocationTrueAndHiddenFalseOrderByNameDesc();
  }

  @Test
  void updateLocation_copiesHomeLocationFlagFromDto() {
    UUID id = UUID.randomUUID();
    Location existing = new Location();
    existing.setId(id);
    existing.setName("Lorville");
    existing.setVersion(1L);
    existing.setHomeLocation(false);

    when(locationRepository.existsByNameIgnoreCaseAndIdNot("Lorville", id)).thenReturn(false);
    when(locationRepository.findById(id)).thenReturn(Optional.of(existing));
    when(locationRepository.saveAndFlush(any(Location.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    LocationDto dto =
        new LocationDto(id, "Lorville", "Hurston", false, true, 1L, null, null, null, null);
    Location result = locationService.updateLocation(id, dto);

    assertTrue(result.getHomeLocation(), "updateLocation must copy the homeLocation flag from DTO");
    verify(catalogueChange).starmapChanged();
  }

  @Test
  void updateLocation_WithoutAChange_AnnouncesNothing() {
    UUID id = UUID.randomUUID();
    Location existing = new Location();
    existing.setId(id);
    existing.setName("Lorville");
    existing.setVersion(1L);
    existing.setHidden(false);
    existing.setHomeLocation(false);
    when(locationRepository.findById(id)).thenReturn(Optional.of(existing));

    locationService.updateLocation(
        id, new LocationDto(id, "Lorville", null, false, false, 1L, null, null, null, null));

    verify(catalogueChange, never()).starmapChanged();
  }

  /**
   * Builds an admin's request for a storage place on an object.
   *
   * @param node the object
   * @param name the place's name
   * @return the request
   */
  private static StoragePlaceCreateRequest placeOn(StarmapObject node, String name) {
    return new StoragePlaceCreateRequest(name, null, false, false, node.getId(), node.getP4kUuid());
  }

  /**
   * Builds the entity the mapper makes of a request.
   *
   * @param request the request
   * @return the new location
   */
  private static Location entityOf(StoragePlaceCreateRequest request) {
    Location location = new Location();
    location.setId(request.starmapObjectId());
    location.setName(request.name());
    return location;
  }

  /**
   * Builds an object the game hides in the starmap of a live system, so it is not visible.
   *
   * @return the object
   */
  private static StarmapObject hiddenNode() {
    StarmapObject node = new StarmapObject();
    node.setId(UUID.randomUUID());
    node.setP4kUuid(UUID.randomUUID());
    node.setHideInStarmap(true);
    node.setStarSystem("stanton");
    node.setPositionX(1.0);
    node.setPositionY(2.0);
    node.setPositionZ(3.0);
    return node;
  }
}
