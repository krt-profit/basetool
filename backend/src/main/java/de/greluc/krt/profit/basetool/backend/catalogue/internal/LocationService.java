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

import de.greluc.krt.profit.basetool.backend.audit.api.AuditChangedFields;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationMapper;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationReferenceDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationUsage;
import de.greluc.krt.profit.basetool.backend.catalogue.api.StoragePlaceCreateRequest;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.kernel.ConstraintViolations;
import de.greluc.krt.profit.basetool.backend.kernel.DuplicateEntityException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.EntityInUseException;
import de.greluc.krt.profit.basetool.backend.kernel.LikePatterns;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import de.greluc.krt.profit.basetool.backend.platform.api.CacheConfig;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cached CRUD service for the admin-curated {@code location} reference table.
 *
 * <p>{@code hidden} removes a row from normal dropdowns; {@code delete} is rejected with {@link
 * EntityInUseException} while any registered {@link LocationUsage} reports the location in use.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LocationService {

  /** The database constraint that keeps two places from one name. */
  static final String UNIQUE_NAME = "location_name_key";

  private static final String NAME_TAKEN = "error.location.name.duplicate";

  private final LocationRepository locationRepository;
  private final LocationMapper locationMapper;
  private final List<LocationUsage> locationUsages;
  private final AuditRecorder auditRecorder;
  private final StarmapObjectRepository starmapObjectRepository;
  private final StarmapObjectLocks objectLocks;
  private final StarmapVisibility starmapVisibility;
  private final UexStoragePlaceRows uexStoragePlaceRows;
  private final StarmapStorageProposals storageProposals;
  private final CatalogueAdminLiveSync adminLiveSync;

  /**
   * Returns cached page of locations.
   *
   * @param pageable page request
   * @param includeHidden true to include hidden entries (admin view)
   * @return cached page of location read models
   */
  @Cacheable(cacheNames = CacheConfig.LOCATIONS_CACHE)
  public Page<LocationDto> getAllLocations(@NotNull Pageable pageable, boolean includeHidden) {
    return withSourceNames(
        includeHidden
            ? locationRepository.findAll(pageable)
            : locationRepository.findByHiddenFalse(pageable));
  }

  /**
   * Pages the locations whose name contains {@code query} case-insensitively; not cached, because
   * the search term would make the cache key unbounded.
   *
   * @param query the search fragment, already stripped and non-blank
   * @param includeHidden true to include hidden entries (admin view)
   * @param pageable page request
   * @return paged matching location read models
   */
  public Page<LocationDto> searchLocations(
      @NotNull String query, boolean includeHidden, @NotNull Pageable pageable) {
    return withSourceNames(
        includeHidden
            ? locationRepository.findByNameContainingIgnoreCase(query, pageable)
            : locationRepository.findByHiddenFalseAndNameContainingIgnoreCase(query, pageable));
  }

  /**
   * Returns all non-hidden locations as id + name reference DTOs, unbounded; payload-bounded
   * pickers use {@link #searchReference(String, Pageable)}.
   *
   * @return all non-hidden locations as reference DTOs
   */
  public List<LocationReferenceDto> findAllReference() {
    return locationRepository.findAllReference();
  }

  /**
   * Uncached live search for the location pickers (REQ-FE-016): pages non-hidden locations whose
   * name contains {@code search}, case-insensitive and literal.
   *
   * @param search the raw name fragment, or {@code null}/blank for the unfiltered first page
   * @param pageable page request from the whitelisted picker sort
   * @return one page of matching non-hidden locations as reference DTOs
   */
  public Page<LocationReferenceDto> searchReference(
      @Nullable String search, @NotNull Pageable pageable) {
    return locationRepository.searchReference(LikePatterns.escapeNullable(search), pageable);
  }

  /**
   * Returns the location.
   *
   * @param id location primary key
   * @return the location read model
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when no match
   */
  @Cacheable(cacheNames = CacheConfig.LOCATIONS_CACHE)
  public LocationDto getLocation(@NotNull UUID id) {
    return withSourceNames(List.of(locationMapper.toDto(requireLocation(id)))).getFirst();
  }

  /**
   * Loads the managed location entity a mutator edits; it never comes from the cache.
   *
   * @param id location primary key
   * @return the managed entity
   */
  private Location requireLocation(UUID id) {
    return Entities.require(locationRepository.findById(id), "Location not found");
  }

  /**
   * Lists only the locations that host a refinery (used by the refinery-order create form). Single
   * fixed-key cache entry shared by every caller.
   *
   * @return cached list of location read models
   */
  @Cacheable(cacheNames = CacheConfig.LOCATIONS_CACHE, key = "'refineries'")
  public List<LocationDto> getRefineryLocations() {
    return withSourceNames(
        locationRepository.findLocationsWithRefinery().stream()
            .map(locationMapper::toDto)
            .toList());
  }

  /**
   * Lists the admin-curated home locations (non-hidden), name descending — the source for the
   * hangar bulk "set home location" picker. Single fixed-key cache entry shared by every caller;
   * evicted whenever a location is created/updated/deleted.
   *
   * @return curated home location read models, name descending
   */
  @Cacheable(cacheNames = CacheConfig.LOCATIONS_CACHE, key = "'homeLocations'")
  public List<LocationDto> getHomeLocations() {
    return withSourceNames(
        locationRepository.findByHomeLocationTrueAndHiddenFalseOrderByNameDesc().stream()
            .map(locationMapper::toDto)
            .toList());
  }

  /**
   * Creates a storage place on a starmap object an admin picked (REQ-P4K-036); it takes over the
   * city and the space station that link to the object.
   *
   * @param request the place and the object as the admin saw it
   * @return the persisted location
   * @throws DuplicateEntityException when another place has the name, ignoring case
   * @throws BusinessConflictException when the object's id stands for another object of the game,
   *     or it already carries a storage place
   */
  @Transactional
  @CacheEvict(cacheNames = CacheConfig.LOCATIONS_CACHE, allEntries = true)
  public Location createLocation(@NotNull StoragePlaceCreateRequest request) {
    if (locationRepository.existsByNameIgnoreCase(request.name())) {
      throw new DuplicateEntityException(NAME_TAKEN);
    }
    UUID objectId =
        requirePlaceableNode(
            new SeenStarmapObject(request.starmapObjectId(), request.starmapObjectGuid()));
    Location location = locationMapper.toNewEntity(request);
    uexStoragePlaceRows.reference(location, objectId);
    Location saved = saveUnlessNameTaken(location);
    auditRecorder.record(
        CatalogueAuditEventType.CATALOGUE_STORAGE_PLACE_CREATED,
        saved.getId(),
        saved.getName(),
        null,
        AuditDetails.of("starmapObjectId", objectId).with("hidden", saved.getHidden()));
    adminLiveSync.starmapChanged();
    return saved;
  }

  /**
   * Locks a starmap object and checks that a new storage place may sit on it (REQ-P4K-036): it is
   * the one the admin saw, is visible (REQ-P4K-038) or carries an open storage-place proposal
   * (REQ-P4K-086), and carries no storage place yet.
   *
   * @param seen the starmap object the admin picked
   * @return the object's id
   * @throws BadRequestException when the object is neither visible nor proposed
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when it does not exist
   * @throws BusinessConflictException when its id stands for another object of the game, or it
   *     already carries a storage place
   */
  @NotNull
  private UUID requirePlaceableNode(@NotNull SeenStarmapObject seen) {
    StarmapObject object = objectLocks.lock(seen);
    if (!StarmapVisibility.isVisible(object, starmapVisibility.liveSystems())
        && !storageProposals.isOpen(object)) {
      throw new BadRequestException(
          "Only a visible starmap object or an open storage-place proposal can carry a storage"
              + " place.");
    }
    if (locationRepository.existsById(seen.id())) {
      throw new BusinessConflictException("The starmap object already carries a storage place.");
    }
    return seen.id();
  }

  /**
   * Updates an existing location. Carries the optimistic-lock version through the DTO.
   *
   * @param id location primary key
   * @param locationDto update payload
   * @return the persisted location
   * @throws DuplicateEntityException when the new name collides with a different row
   * @throws ObjectOptimisticLockingFailureException when the supplied version is stale
   */
  @Transactional
  @CacheEvict(cacheNames = CacheConfig.LOCATIONS_CACHE, allEntries = true)
  public Location updateLocation(@NotNull UUID id, @NotNull LocationDto locationDto) {
    if (locationRepository.existsByNameIgnoreCaseAndIdNot(locationDto.name(), id)) {
      throw new DuplicateEntityException(NAME_TAKEN);
    }
    Location location = requireLocation(id);

    OptimisticLock.check(location.getVersion(), locationDto.version(), Location.class, id);

    AuditChangedFields changed =
        AuditChangedFields.create()
            .compare("name", location.getName(), locationDto.name())
            .compare("description", location.getDescription(), locationDto.description())
            .compare("hidden", location.getHidden(), locationDto.hidden())
            .compare("homeLocation", location.getHomeLocation(), locationDto.homeLocation());
    if (!changed.isEmpty()) {
      auditRecorder.record(
          CatalogueAuditEventType.CATALOGUE_LOCATION_UPDATED,
          id,
          locationDto.name(),
          null,
          changed.toDetails());
      adminLiveSync.starmapChanged();
    }
    location.setName(locationDto.name());
    location.setDescription(locationDto.description());
    location.setHidden(locationDto.hidden());
    location.setHomeLocation(locationDto.homeLocation());
    return saveUnlessNameTaken(location);
  }

  /**
   * Writes a location at once, so a name another admin took since the check is refused as the check
   * refuses it.
   *
   * @param location the location to write
   * @return the persisted location
   * @throws DuplicateEntityException when another place has the name by now
   */
  @NotNull
  private Location saveUnlessNameTaken(@NotNull Location location) {
    try {
      return locationRepository.saveAndFlush(location);
    } catch (DataIntegrityViolationException failure) {
      if (ConstraintViolations.isOf(failure, UNIQUE_NAME)) {
        throw new DuplicateEntityException(NAME_TAKEN, "name", failure);
      }
      throw failure;
    }
  }

  /**
   * Hides the offered storage place on a starmap object for a review case whose registration is
   * gone (REQ-P4K-088): it leaves the pickers and gets its own {@code CATALOGUE_LOCATION_UPDATED}
   * event, and the admin starmap page is told after the commit. Runs inside the caller's
   * transaction.
   *
   * @param id the starmap object, whose id its place shares
   * @return whether it hid a place; {@code false} when none is offered there
   */
  @Transactional(propagation = Propagation.MANDATORY)
  @CacheEvict(cacheNames = CacheConfig.LOCATIONS_CACHE, allEntries = true)
  public boolean hideStoragePlace(@NotNull UUID id) {
    Location place = locationRepository.findById(id).orElse(null);
    if (place == null || Boolean.TRUE.equals(place.getHidden())) {
      return false;
    }
    auditRecorder.record(
        CatalogueAuditEventType.CATALOGUE_LOCATION_UPDATED,
        place.getId(),
        place.getName(),
        null,
        AuditChangedFields.create().compare("hidden", place.getHidden(), true).toDetails());
    place.setHidden(true);
    adminLiveSync.starmapChanged();
    return true;
  }

  /**
   * Hard-deletes a location after checking it is unreferenced, and announces the admin starmap
   * page's section, whose object is without a storage place afterwards.
   *
   * @param id location primary key
   * @throws EntityInUseException when a registered usage still references the location; the first
   *     one by position names it
   */
  @Transactional
  @CacheEvict(cacheNames = CacheConfig.LOCATIONS_CACHE, allEntries = true)
  public void deleteLocation(@NotNull UUID id) {
    List<LocationUsage> inAskingOrder =
        locationUsages.stream().sorted(Comparator.comparingInt(LocationUsage::position)).toList();
    for (LocationUsage usage : inAskingOrder) {
      if (usage.isUsed(id)) {
        throw new EntityInUseException(
            "Cannot delete location: It is currently used by one or more " + usage.users() + ".");
      }
    }
    Location location = requireLocation(id);
    uexStoragePlaceRows.placeDeleted(location);
    locationRepository.delete(location);
    auditRecorder.record(
        CatalogueAuditEventType.CATALOGUE_LOCATION_DELETED, id, location.getName(), null, null);
    adminLiveSync.starmapChanged();
  }

  /**
   * Adds the P4K and UEX names to a page of locations (REQ-P4K-037).
   *
   * @param page the page of entities
   * @return the page of DTOs
   */
  @NotNull
  private Page<LocationDto> withSourceNames(@NotNull Page<Location> page) {
    List<LocationDto> dtos = page.getContent().stream().map(locationMapper::toDto).toList();
    return new PageImpl<>(withSourceNames(dtos), page.getPageable(), page.getTotalElements());
  }

  /**
   * Adds to locations, in one query, the P4K names of their starmap objects and the UEX names of
   * their cities and space stations.
   *
   * @param dtos the locations
   * @return the locations with the names their sources give them
   */
  @NotNull
  private List<LocationDto> withSourceNames(@NotNull List<LocationDto> dtos) {
    if (dtos.isEmpty()) {
      return dtos;
    }
    Map<UUID, SourceNames> names = new HashMap<>();
    for (Object[] tuple :
        starmapObjectRepository.findSourceNamesOfLocations(
            dtos.stream().map(LocationDto::id).toList())) {
      names.put(
          (UUID) tuple[0],
          new SourceNames((String) tuple[1], (String) tuple[2], (String) tuple[3]));
    }
    return dtos.stream()
        .map(dto -> {
          SourceNames sources = names.get(dto.id());
          return sources == null
              ? dto
              : dto.withSourceNames(sources.p4kName(), sources.p4kNameDe(), sources.uexName());
        })
        .toList();
  }

  /**
   * The names the sources of a location give it.
   *
   * @param p4kName the English P4K name
   * @param p4kNameDe the German P4K name
   * @param uexName the UEX name
   */
  private record SourceNames(
      @Nullable String p4kName, @Nullable String p4kNameDe, @Nullable String uexName) {}
}
