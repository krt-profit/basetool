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
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationReferenceDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository.StationStoragePlaceRow;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SurfaceType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.events.TravelDataChangedEvent;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.LikePatterns;
import de.greluc.krt.profit.basetool.backend.kernel.ListPages;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import de.greluc.krt.profit.basetool.backend.platform.api.CacheConfig;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The admin side of the starmap (REQ-P4K-034…038, ADR-0345): lists the objects with their
 * visibility and storage registration (REQ-P4K-083), sets or clears an object's visibility override
 * and surface type, lists the UEX location rows with their links, and sets, clears or releases a
 * link by hand. Every mutation records one {@code CATALOGUE} audit event (REQ-P4K-046), pokes the
 * admin room's {@code starmap} section and, when it can move a place, has the travel geometry
 * rebuilt (REQ-TRADE-043).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StarmapAdminService {

  /**
   * How long a link write waits for the lock: at most half the frontend's shortest limit, so the
   * write or its refusal answers before the frontend gives up on the request.
   */
  static final Duration LOCK_WAIT = Duration.ofMillis(1500);

  /** The label the shared sync lock logs while a link changes. */
  private static final String LINK_LOCK_LABEL = "starmap link change";

  /** The label the shared sync lock logs while a storage place moves. */
  private static final String RELINK_LOCK_LABEL = "storage place relink";

  private final StarmapObjectRepository objectRepository;
  private final StarmapPlaceRows placeRows;
  private final StarmapVisibility visibility;
  private final LocationRepository locationRepository;
  private final UexStoragePlaceRows uexStoragePlaceRows;
  private final StarmapLinkChanger linkChanger;
  private final StoragePlaceRelinker storagePlaceRelinker;
  private final SyncCoordinator syncCoordinator;
  private final AuditRecorder auditRecorder;
  private final CatalogueAdminLiveSync adminLiveSync;
  private final ApplicationEventPublisher events;

  /**
   * Pages the starmap objects, each with its visibility, storage place and storage registration.
   *
   * @param starSystem the star system folder to show, or {@code null} for all
   * @param type the type to show, or {@code null} for all
   * @param query a fragment of the class name or either name, compared without blanks, or {@code
   *     null}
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
            query == null ? null : LikePatterns.contains(nameKey(query)),
            pageable);
    Set<String> liveSystems = visibility.liveSystems();
    Map<UUID, String> places = storagePlaces(page.getContent());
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
      events.publishEvent(new TravelDataChangedEvent());
    }
    return toDto(object);
  }

  /**
   * Sets or clears how the starmap draws a planet or moon (REQ-P4K-118); no APPLY writes it. An
   * unchanged type records nothing.
   *
   * @param id the planet or moon
   * @param surfaceType the surface type, or {@code null} for none
   * @param version the object version the admin saw
   * @return the object after the change
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when no object has the
   *     id
   * @throws ObjectOptimisticLockingFailureException when the version is stale
   * @throws BadRequestException when the object is no planet or moon
   */
  @Transactional
  @NotNull
  public StarmapObjectAdminDto changeSurfaceType(
      @NotNull UUID id, @Nullable SurfaceType surfaceType, long version) {
    StarmapObject object = requireObject(id);
    OptimisticLock.checkRequired(object.getVersion(), version, StarmapObject.class, id);
    if (surfaceType != null && !SurfaceType.fits(object.getType())) {
      throw new BadRequestException("Only a planet or moon has a surface type.");
    }
    SurfaceType previous = object.getSurfaceType();
    if (previous != surfaceType) {
      object.setSurfaceType(surfaceType);
      objectRepository.saveAndFlush(object);
      auditRecorder.record(
          CatalogueAuditEventType.CATALOGUE_STARMAP_SURFACE_TYPE_CHANGED,
          object.getId(),
          object.getClassName(),
          null,
          AuditDetails.of("surfaceType", nameOf(surfaceType))
              .with("previousSurfaceType", nameOf(previous)));
      adminLiveSync.starmapChanged();
    }
    return toDto(object);
  }

  /**
   * Names a surface type in the audit log.
   *
   * @param surfaceType the surface type, or {@code null} for none
   * @return its constant, or {@code NONE}
   */
  @NotNull
  private static String nameOf(@Nullable SurfaceType surfaceType) {
    return surfaceType == null ? "NONE" : surfaceType.name();
  }

  /**
   * Pages the rows of one UEX location table with their links, ordered by name.
   *
   * @param kind the table
   * @param query a fragment of the row's name, compared without blanks, or {@code null}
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
    String fragment = query == null ? "" : nameKey(query);
    List<StarmapPlaceRow> rows =
        placeRows.rows(kind).stream()
            .filter(r -> !unlinkedOnly || r.starmapObjectId() == null)
            .filter(r ->
                fragment.isEmpty() || (r.name() != null && nameKey(r.name()).contains(fragment)))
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
   * Sets, clears or releases a UEX location row's starmap link by hand (REQ-P4K-035), unless a
   * catalogue import or sync is running.
   *
   * @param change the change with the state the admin saw
   * @return the row after the change
   * @throws BusinessConflictException when an import or sync is running, or the change is refused
   */
  @Transactional(propagation = Propagation.SUPPORTS)
  @NotNull
  public StarmapPlaceLinkDto changeLink(@NotNull StarmapLinkChange change) {
    return whileNoSyncRuns(LINK_LOCK_LABEL, () -> linkChanger.change(change));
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
    return whileNoSyncRuns(RELINK_LOCK_LABEL, () -> storagePlaceRelinker.relink(move));
  }

  /**
   * Runs a link write, its transaction included, under the lock the imports and syncs share, so it
   * never waits for a starmap object an import holds while the import waits for one of its own. It
   * waits {@link #LOCK_WAIT} for the lock.
   *
   * @param label the name the lock logs
   * @param write the write
   * @return the row after the write
   * @throws BusinessConflictException when the lock stays held, by an import, a sync or another
   *     admin's change
   */
  @NotNull
  private StarmapPlaceLinkDto whileNoSyncRuns(
      @NotNull String label, @NotNull Supplier<StarmapPlaceLinkDto> write) {
    AtomicReference<StarmapPlaceLinkDto> written = new AtomicReference<>();
    if (!syncCoordinator.tryRunExclusively(label, LOCK_WAIT, () -> written.set(write.get()))) {
      throw new BusinessConflictException(
          "A P4K import, a Wiki or UEX sync or another admin's change is running; change the link"
              + " once it has finished.");
    }
    return Objects.requireNonNull(written.get());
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
   * Reads the storage places on a set of objects.
   *
   * @param objects the objects
   * @return the places' curated names by their id, which is the object's (REQ-P4K-115)
   */
  @NotNull
  private Map<UUID, String> storagePlaces(@NotNull List<StarmapObject> objects) {
    return objects.isEmpty()
        ? Map.of()
        : locationRepository
            .findReferencesIn(objects.stream().map(StarmapObject::getId).toList())
            .stream()
            .collect(Collectors.toMap(LocationReferenceDto::id, LocationReferenceDto::name));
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
   * Maps one object with what is read for it alone.
   *
   * @param object the object
   * @return its DTO
   */
  @NotNull
  private StarmapObjectAdminDto toDto(@NotNull StarmapObject object) {
    List<StarmapObject> one = List.of(object);
    return toDto(
        object,
        visibility.liveSystems(),
        storagePlaces(one),
        inventoryOf(object, storageInventories(one)));
  }

  /**
   * Maps an object.
   *
   * @param o the object
   * @param liveSystems the live star systems
   * @param storagePlaces the storage places' names by object
   * @param inventory the object whose storage it uses, or {@code null}
   * @return its DTO
   */
  @NotNull
  private static StarmapObjectAdminDto toDto(
      @NotNull StarmapObject o,
      @NotNull Set<String> liveSystems,
      @NotNull Map<UUID, String> storagePlaces,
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
        o.getSurfaceType(),
        SurfaceType.fits(o.getType()),
        StarmapVisibility.isVisible(o, liveSystems),
        o.isP4kRetired(),
        storagePlaces.containsKey(o.getId()) ? o.getId() : null,
        storagePlaces.get(o.getId()),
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
   * Folds a name or a search text to what the searches compare.
   *
   * @param text the name or the search text
   * @return the text in lower case and without blanks
   */
  @NotNull
  private static String nameKey(@NotNull String text) {
    return text.toLowerCase(Locale.ROOT).replace(" ", "");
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
