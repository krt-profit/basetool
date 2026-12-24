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
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository.StationStoragePlaceRow;
import de.greluc.krt.profit.basetool.backend.catalogue.api.events.TravelDataChangedEvent;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.UexStoragePlaceRows.NewReference;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.platform.api.CacheConfig;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sets, clears or releases the starmap link of a UEX location by hand (REQ-P4K-035) and settles the
 * storage places it touches (REQ-P4K-036, REQ-P4K-117). The caller holds the lock of the {@link
 * SyncCoordinator}.
 */
@Component
@RequiredArgsConstructor
public class StarmapLinkChanger {

  private final StarmapObjectRepository objectRepository;
  private final StarmapObjectLocks objectLocks;
  private final StarmapPlaceRows placeRows;
  private final UexStoragePlaceRows uexStoragePlaceRows;
  private final AuditRecorder auditRecorder;
  private final CatalogueAdminLiveSync adminLiveSync;
  private final ApplicationEventPublisher events;

  /**
   * Changes a row's link when the row still holds the link the admin saw. A city or space station
   * with a storage place links to another object only when the change leaves the place on its own,
   * and its link is not cleared. A storage place on the linked object takes the city or space
   * station it lacks once the admin confirmed it.
   *
   * @param change the change with the state the admin saw
   * @return the row after the change
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when the row or a named
   *     object does not exist
   * @throws BusinessConflictException when the row's storage place is not the one the change names,
   *     when the linked object's place would take the row unconfirmed, or when a named id stands
   *     for another object of the game
   * @throws ObjectOptimisticLockingFailureException when the row's link changed meanwhile
   */
  @Transactional
  @CacheEvict(cacheNames = CacheConfig.LOCATIONS_CACHE, allEntries = true)
  @NotNull
  public StarmapPlaceLinkDto change(@NotNull StarmapLinkChange change) {
    final UUID id = change.rowId();
    objectLocks.lock(change.seenObjects(), change.expectedObjectId());
    final StarmapPlaceRow before = requireRow(change);
    requireNamedStoragePlace(change, uexStoragePlaceRows.storagePlacesByStation().get(id));
    if (!placeRows.manualLink(
        change.kind(),
        id,
        change.targetId(),
        change.action() != StarmapLinkAction.RELEASE,
        change.expectedObjectId(),
        change.expectedManual())) {
      throw new ObjectOptimisticLockingFailureException(change.kind().getTable(), id);
    }
    final List<NewReference> taken = settleStoragePlaces(change);
    final StarmapPlaceRow after = requireRow(change);
    StationStoragePlaceRow storagePlace = uexStoragePlaceRows.storagePlacesByStation().get(id);
    recordLink(change, before, storagePlace, taken);
    adminLiveSync.starmapLinksChanged();
    events.publishEvent(new TravelDataChangedEvent());
    return StarmapPlaceLinkDto.of(
        after,
        object(after.starmapObjectId()),
        storagePlace,
        storagePlace == null ? null : object(storagePlace.getLocationId()));
  }

  /**
   * Loads the row a change names.
   *
   * @param change the change
   * @return the row
   */
  @NotNull
  private StarmapPlaceRow requireRow(@NotNull StarmapLinkChange change) {
    return Entities.require(placeRows.row(change.kind(), change.rowId()), "UEX location not found");
  }

  /**
   * Loads an object the changed row shows.
   *
   * @param id the object, or {@code null}
   * @return the object, or {@code null} without one
   */
  @Nullable
  private StarmapObject object(@Nullable UUID id) {
    return id == null ? null : objectRepository.findById(id).orElse(null);
  }

  /**
   * Refuses a change that would silently take a row's storage place along or lose it, or that names
   * another place than the row has.
   *
   * @param change the change
   * @param storagePlace the row's storage place, or {@code null}
   */
  private static void requireNamedStoragePlace(
      @NotNull StarmapLinkChange change, @Nullable StationStoragePlaceRow storagePlace) {
    UUID targetId = change.targetId();
    UUID placeId = storagePlace == null ? null : storagePlace.getLocationId();
    if (change.leftStoragePlace() != null) {
      UUID leftId = change.leftStoragePlace().id();
      if (!leftId.equals(placeId) || leftId.equals(targetId)) {
        throw new BusinessConflictException("The storage place of the location changed meanwhile.");
      }
      return;
    }
    if (placeId == null) {
      return;
    }
    if (change.action() == StarmapLinkAction.CLEAR) {
      throw new BusinessConflictException(
          "The link of a city or space station with a storage place cannot be cleared.");
    }
    if (change.action() == StarmapLinkAction.SET && !placeId.equals(targetId)) {
      throw new BusinessConflictException(
          "The link would move the storage place of the location, which the request does not"
              + " name.");
    }
  }

  /**
   * Takes the row from the storage place it leaves and gives the place on the linked object the
   * rows it lacks.
   *
   * @param change the change, its link written
   * @return the rows both places took
   * @throws BusinessConflictException when the linked object's place would take the row unconfirmed
   */
  @NotNull
  @Unmodifiable
  private List<NewReference> settleStoragePlaces(@NotNull StarmapLinkChange change) {
    List<NewReference> left =
        change.leftStoragePlace() == null
            ? List.of()
            : uexStoragePlaceRows.leave(change.leftStoragePlace().id(), change.kind());
    UUID targetId = change.targetId();
    if (change.action() != StarmapLinkAction.SET || targetId == null) {
      return left;
    }
    List<NewReference> joined = uexStoragePlaceRows.completeReferences(targetId);
    if (!change.joinsStoragePlace()
        && joined.stream().anyMatch(reference -> reference.row().id().equals(change.rowId()))) {
      throw new BusinessConflictException(
          "The storage place on the starmap object would take the location, which the request"
              + " does not confirm.");
    }
    return Stream.concat(left.stream(), joined.stream()).toList();
  }

  /**
   * Records a link change; a set link names the storage place it left, the one the row has now, and
   * every other row a storage place took or gave up for it.
   *
   * @param change the change
   * @param before the row before it
   * @param storagePlace the row's storage place after it, or {@code null}
   * @param taken the rows the storage places took
   */
  private void recordLink(
      @NotNull StarmapLinkChange change,
      @NotNull StarmapPlaceRow before,
      @Nullable StationStoragePlaceRow storagePlace,
      @NotNull List<NewReference> taken) {
    AuditDetails details =
        AuditDetails.of("kind", change.kind().name())
            .with("starmapObjectId", change.targetId())
            .with("previousStarmapObjectId", before.starmapObjectId());
    if (change.leftStoragePlace() != null) {
      UUID leftId = change.leftStoragePlace().id();
      details.with("leftStoragePlaceId", leftId);
      withRows(details, "leftStoragePlaceTakenBy", othersAt(leftId, change, taken));
    }
    if (change.action() == StarmapLinkAction.SET && storagePlace != null) {
      details.with("storagePlaceId", storagePlace.getLocationId());
    }
    if (change.targetId() != null) {
      withRows(details, "storagePlaceTakenBy", othersAt(change.targetId(), change, taken));
    }
    withRows(
        details,
        "replacedRowIds",
        taken.stream()
            .map(NewReference::previous)
            .filter(Objects::nonNull)
            .map(StarmapPlaceRow::id));
    auditRecorder.record(
        switch (change.action()) {
          case SET -> CatalogueAuditEventType.CATALOGUE_STARMAP_LINK_SET;
          case CLEAR -> CatalogueAuditEventType.CATALOGUE_STARMAP_LINK_CLEARED;
          case RELEASE -> CatalogueAuditEventType.CATALOGUE_STARMAP_LINK_RELEASED;
        },
        change.rowId(),
        before.name(),
        null,
        details);
  }

  /**
   * Picks the rows a storage place took beside the changed one.
   *
   * @param placeId the storage place
   * @param change the change
   * @param taken the rows the storage places took
   * @return their ids
   */
  @NotNull
  private static Stream<UUID> othersAt(
      @NotNull UUID placeId, @NotNull StarmapLinkChange change, @NotNull List<NewReference> taken) {
    return taken.stream()
        .filter(reference -> reference.placeId().equals(placeId))
        .map(reference -> reference.row().id())
        .filter(rowId -> !rowId.equals(change.rowId()));
  }

  /**
   * Adds row ids to the details of an event, comma-separated, unless there are none.
   *
   * @param details the details
   * @param key the key
   * @param rowIds the ids
   */
  private static void withRows(
      @NotNull AuditDetails details, @NotNull String key, @NotNull Stream<UUID> rowIds) {
    String ids = rowIds.map(UUID::toString).collect(Collectors.joining(","));
    if (!ids.isEmpty()) {
      details.with(key, ids);
    }
  }
}
