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

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository.StationStoragePlaceRow;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.LikePatterns;
import de.greluc.krt.profit.basetool.backend.kernel.ListPages;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import de.greluc.krt.profit.basetool.backend.platform.api.CacheConfig;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The admin side of the starmap (REQ-P4K-034…038, ADR-0345): lists the objects with their
 * visibility and storage registration (REQ-P4K-083), sets or clears an object's visibility
 * override, lists the UEX location rows with their links, and sets, clears or releases a link by
 * hand. Every mutation records one {@code CATALOGUE} audit event (REQ-P4K-046) and pokes the admin
 * room's {@code starmap} section.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StarmapAdminService {

  /** The label the shared sync lock logs while a storage place moves. */
  private static final String RELINK_LOCK_LABEL = "storage place relink";

  private final StarmapObjectRepository objectRepository;
  private final StarmapObjectLocks objectLocks;
  private final StarmapPlaceRows placeRows;
  private final StarmapVisibility visibility;
  private final LocationRepository locationRepository;
  private final UexStoragePlaceRows uexStoragePlaceRows;
  private final StoragePlaceRelinker storagePlaceRelinker;
  private final SyncCoordinator syncCoordinator;
  private final AuditRecorder auditRecorder;
  private final CatalogueAdminLiveSync adminLiveSync;

  /**
   * Pages the starmap objects, each with its visibility, storage place and storage registration.
   *
   * @param starSystem the star system folder to show, or {@code null} for all
   * @param type the type to show, or {@code null} for all
   * @param query a fragment of the class name or either name, or {@code null}
   * @param pageable the page and its sort
   * @return the page of objects
   */
  @NotNull
  public Page<StarmapObjectAdminDto> objects(
      @Nullable String starSystem,
      @Nullable String type,
      @Nullable String query,
      @NotNull Pageable pageable) {
    Page<StarmapObject> page =
        objectRepository.search(
            lower(starSystem),
            lower(type),
            query == null ? null : LikePatterns.contains(query.toLowerCase(Locale.ROOT)),
            pageable);
    Set<String> liveSystems = visibility.liveSystems();
    Set<UUID> places = storagePlaces(page.getContent());
    Map<UUID, StarmapObject> inventories = storageInventories(page.getContent());
    return page.map(o -> toDto(o, liveSystems, places, inventoryOf(o, inventories)));
  }

  /**
   * Sets or clears an object's visibility override (REQ-P4K-038); the override survives every
   * APPLY. An unchanged override records nothing.
   *
   * @param id the object
   * @param override the override, or {@code null} to let the rule decide
   * @param version the object version the admin saw
   * @return the object after the change
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when no object has the
   *     id
   * @throws ObjectOptimisticLockingFailureException when the version is stale
   */
  @Transactional
  @CacheEvict(cacheNames = CacheConfig.LOCATIONS_CACHE, allEntries = true)
  @NotNull
  public StarmapObjectAdminDto overrideVisibility(
      @NotNull UUID id, @Nullable StarmapVisibilityOverride override, long version) {
    StarmapObject object = requireObject(id);
    OptimisticLock.checkRequired(object.getVersion(), version, StarmapObject.class, id);
    if (object.getVisibilityOverride() != override) {
      object.setVisibilityOverride(override);
      objectRepository.saveAndFlush(object);
      auditRecorder.record(
          CatalogueAuditEventType.CATALOGUE_STARMAP_VISIBILITY_OVERRIDDEN,
          object.getId(),
          object.getClassName(),
          null,
          AuditDetails.of("visibility", override == null ? "RULE" : override.name()));
      adminLiveSync.starmapChanged();
    }
    List<StarmapObject> one = List.of(object);
    return toDto(
        object,
        visibility.liveSystems(),
        storagePlaces(one),
        inventoryOf(object, storageInventories(one)));
  }

  /**
   * Pages the rows of one UEX location table with their links, ordered by name.
   *
   * @param kind the table
   * @param query a fragment of the row's name, or {@code null}
   * @param unlinkedOnly whether only unlinked rows are listed
   * @param pageable the page
   * @return the page of rows
   */
  @NotNull
  public Page<StarmapPlaceLinkDto> places(
      @NotNull StarmapPlaceKind kind,
      @Nullable String query,
      boolean unlinkedOnly,
      @NotNull Pageable pageable) {
    String fragment = lower(query);
    List<StarmapPlaceRow> rows =
        placeRows.rows(kind).stream()
            .filter(r -> !unlinkedOnly || r.starmapObjectId() == null)
            .filter(r ->
                fragment == null
                    || (r.name() != null && r.name().toLowerCase(Locale.ROOT).contains(fragment)))
            .sorted(
                Comparator.comparing(
                    StarmapPlaceRow::name, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)))
            .toList();
    Page<StarmapPlaceRow> page = ListPages.page(rows, pageable);
    Map<UUID, StationStoragePlaceRow> storagePlaces = uexStoragePlaceRows.storagePlacesByStation();
    Map<UUID, StarmapObject> objects = shownObjects(page.getContent(), storagePlaces);
    return page.map(r -> toDto(r, objects, storagePlaces.get(r.id())));
  }

  /**
   * Sets, clears or releases a UEX location row's starmap link by hand (REQ-P4K-035), when the row
   * still holds the link the admin saw. The link of a city or space station with a storage place is
   * not cleared, and only {@link #relinkStoragePlace} sets it to another object than the place's. A
   * storage place on the linked object takes the city or space station it lacks (REQ-P4K-036).
   *
   * @param kind the table
   * @param id the row
   * @param action what the admin does
   * @param picked the object for {@link StarmapLinkAction#SET} as the admin saw it, else ignored
   * @param expectedStarmapObjectId the link the admin saw
   * @param expectedManual the manual flag the admin saw
   * @return the row after the change
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when the row or the
   *     object does not exist
   * @throws BadRequestException when {@code SET} names no object
   * @throws BusinessConflictException when {@code CLEAR}, or {@code SET} to another object, meets a
   *     row with a storage place, or the picked id stands for another object of the game
   * @throws ObjectOptimisticLockingFailureException when the row's link changed meanwhile
   */
  @Transactional
  @CacheEvict(cacheNames = CacheConfig.LOCATIONS_CACHE, allEntries = true)
  @NotNull
  public StarmapPlaceLinkDto changeLink(
      @NotNull StarmapPlaceKind kind,
      @NotNull UUID id,
      @NotNull StarmapLinkAction action,
      @Nullable SeenStarmapObject picked,
      @Nullable UUID expectedStarmapObjectId,
      boolean expectedManual) {
    List<SeenStarmapObject> named =
        switch (action) {
          case SET -> {
            if (picked == null) {
              throw new BadRequestException("A link names the starmap object and its P4K GUID.");
            }
            yield List.of(picked);
          }
          case CLEAR, RELEASE -> List.of();
        };
    objectLocks.lock(named, expectedStarmapObjectId);
    StarmapPlaceRow row = requireRow(kind, id);
    StationStoragePlaceRow storagePlace = uexStoragePlaceRows.storagePlacesByStation().get(id);
    if (action == StarmapLinkAction.CLEAR && storagePlace != null) {
      throw new BusinessConflictException(
          "The link of a city or space station with a storage place cannot be cleared.");
    }
    UUID targetId =
        switch (action) {
          case SET -> named.getFirst().id();
          case CLEAR -> null;
          case RELEASE -> expectedStarmapObjectId;
        };
    if (action == StarmapLinkAction.SET
        && storagePlace != null
        && !storagePlace.getLocationId().equals(targetId)) {
      throw new BusinessConflictException(
          "The link would move the storage place of the location, which the request does not"
              + " name.");
    }
    boolean written =
        placeRows.manualLink(
            kind,
            id,
            targetId,
            action != StarmapLinkAction.RELEASE,
            expectedStarmapObjectId,
            expectedManual);
    if (!written) {
      throw new ObjectOptimisticLockingFailureException(kind.getTable(), id);
    }
    auditRecorder.record(
        switch (action) {
          case SET -> CatalogueAuditEventType.CATALOGUE_STARMAP_LINK_SET;
          case CLEAR -> CatalogueAuditEventType.CATALOGUE_STARMAP_LINK_CLEARED;
          case RELEASE -> CatalogueAuditEventType.CATALOGUE_STARMAP_LINK_RELEASED;
        },
        id,
        row.name(),
        null,
        AuditDetails.of("kind", kind.name())
            .with("starmapObjectId", targetId)
            .with("previousStarmapObjectId", row.starmapObjectId()));
    if (action == StarmapLinkAction.SET && targetId != null) {
      uexStoragePlaceRows.completeReferences(targetId);
    }
    adminLiveSync.starmapLinksChanged();
    StarmapPlaceRow after = requireRow(kind, id);
    Map<UUID, StationStoragePlaceRow> storagePlaces = uexStoragePlaceRows.storagePlacesByStation();
    return toDto(after, shownObjects(List.of(after), storagePlaces), storagePlaces.get(id));
  }

  /**
   * Moves the storage place of a city or space station to another object by relinking the station
   * (REQ-P4K-117), unless a catalogue import or sync is running.
   *
   * @param move the move the admin confirmed
   * @return the station's row after the move
   * @throws BusinessConflictException when an import or sync is running, or the move is refused
   */
  @Transactional(propagation = Propagation.SUPPORTS)
  @NotNull
  public StarmapPlaceLinkDto relinkStoragePlace(StoragePlaceRelinker.@NotNull Relink move) {
    AtomicReference<StarmapPlaceLinkDto> moved = new AtomicReference<>();
    if (!syncCoordinator.tryRunExclusively(
        RELINK_LOCK_LABEL, () -> moved.set(storagePlaceRelinker.relink(move)))) {
      throw new BusinessConflictException(
          "A P4K import or a Wiki or UEX sync is running; move the storage place once it has"
              + " finished.");
    }
    return Objects.requireNonNull(moved.get());
  }

  /**
   * Loads an object.
   *
   * @param id the object
   * @return the object
   */
  @NotNull
  private StarmapObject requireObject(@NotNull UUID id) {
    return Entities.require(objectRepository.findById(id), "Starmap object not found");
  }

  /**
   * Loads a UEX location row.
   *
   * @param kind the table
   * @param id the row
   * @return the row
   */
  @NotNull
  private StarmapPlaceRow requireRow(@NotNull StarmapPlaceKind kind, @NotNull UUID id) {
    return Entities.require(placeRows.row(kind, id), "UEX location not found");
  }

  /**
   * Reads which of a set of objects carry a storage place.
   *
   * @param objects the objects
   * @return the ids of those that do, which are the places' ids (REQ-P4K-115)
   */
  @NotNull
  private Set<UUID> storagePlaces(@NotNull List<StarmapObject> objects) {
    return objects.isEmpty()
        ? Set.of()
        : Set.copyOf(
            locationRepository.findIdsIn(objects.stream().map(StarmapObject::getId).toList()));
  }

  /**
   * Reads the objects whose storage a set of objects uses (REQ-P4K-083).
   *
   * @param objects the objects
   * @return the storage inventories by id
   */
  @NotNull
  private Map<UUID, StarmapObject> storageInventories(@NotNull List<StarmapObject> objects) {
    return objectsById(
        objects.stream()
            .map(StarmapObject::getStorageInventoryId)
            .filter(Objects::nonNull)
            .distinct()
            .toList());
  }

  /**
   * Picks the object whose storage an object uses.
   *
   * @param object the object
   * @param inventories the storage inventories by id
   * @return the storage inventory, or {@code null} when the object uses none
   */
  @Nullable
  private static StarmapObject inventoryOf(
      @NotNull StarmapObject object, @NotNull Map<UUID, StarmapObject> inventories) {
    UUID inventoryId = object.getStorageInventoryId();
    return inventoryId == null ? null : inventories.get(inventoryId);
  }

  /**
   * Reads the objects some rows link to and the objects their storage places stand for.
   *
   * @param rows the rows
   * @param storagePlaces the storage places by row
   * @return the objects by id
   */
  @NotNull
  private Map<UUID, StarmapObject> shownObjects(
      @NotNull List<StarmapPlaceRow> rows,
      @NotNull Map<UUID, StationStoragePlaceRow> storagePlaces) {
    Stream<UUID> placed =
        rows.stream()
            .map(row -> storagePlaces.get(row.id()))
            .filter(Objects::nonNull)
            .map(StationStoragePlaceRow::getLocationId);
    return objectsById(
        Stream.concat(
                rows.stream().map(StarmapPlaceRow::starmapObjectId).filter(Objects::nonNull),
                placed)
            .distinct()
            .toList());
  }

  /**
   * Reads a set of objects in one query.
   *
   * @param ids the object ids
   * @return the objects by id
   */
  @NotNull
  private Map<UUID, StarmapObject> objectsById(@NotNull List<UUID> ids) {
    return ids.isEmpty()
        ? Map.of()
        : objectRepository.findByIdIn(ids).stream()
            .collect(Collectors.toMap(StarmapObject::getId, Function.identity()));
  }

  /**
   * Maps an object.
   *
   * @param o the object
   * @param liveSystems the live star systems
   * @param storagePlaces the storage places
   * @param inventory the object whose storage it uses, or {@code null}
   * @return its DTO
   */
  @NotNull
  private static StarmapObjectAdminDto toDto(
      @NotNull StarmapObject o,
      @NotNull Set<String> liveSystems,
      @NotNull Set<UUID> storagePlaces,
      @Nullable StarmapObject inventory) {
    return new StarmapObjectAdminDto(
        o.getId(),
        Objects.requireNonNullElse(o.getVersion(), 0L),
        o.getP4kUuid(),
        o.getClassName(),
        o.getType(),
        o.getStarSystem(),
        o.getParentId(),
        o.getName(),
        o.getNameDe(),
        o.getHideInStarmap(),
        o.hasPosition(),
        o.getVisibilityOverride(),
        StarmapVisibility.isVisible(o, liveSystems),
        o.isP4kRetired(),
        storagePlaces.contains(o.getId()) ? o.getId() : null,
        StarmapStorageDto.of(o),
        inventory == null ? null : StarmapObjectRefDto.of(inventory));
  }

  /**
   * Maps a UEX location row.
   *
   * @param row the row
   * @param objects the objects by id, as {@link #shownObjects} reads them
   * @param storagePlace its storage place, or {@code null}
   * @return its DTO
   */
  @NotNull
  private static StarmapPlaceLinkDto toDto(
      @NotNull StarmapPlaceRow row,
      @NotNull Map<UUID, StarmapObject> objects,
      @Nullable StationStoragePlaceRow storagePlace) {
    return StarmapPlaceLinkDto.of(
        row,
        row.starmapObjectId() == null ? null : objects.get(row.starmapObjectId()),
        storagePlace,
        storagePlace == null ? null : objects.get(storagePlace.getLocationId()));
  }

  /**
   * Lower-cases and strips a filter.
   *
   * @param value the filter, or {@code null}
   * @return the lower-case filter, or {@code null} when blank
   */
  @Nullable
  private static String lower(@Nullable String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    return value.strip().toLowerCase(Locale.ROOT);
  }
}
