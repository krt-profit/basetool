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
import de.greluc.krt.profit.basetool.backend.catalogue.api.events.TravelDataChangedEvent;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.platform.api.CacheConfig;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Moves the storage place of a city or space station to another starmap object by relinking the
 * station (REQ-P4K-117): the place keeps its id, its stock and its name and stands for the new
 * object, whose former id the old object takes. The caller holds the {@link SyncCoordinator} lock.
 */
@Component
@RequiredArgsConstructor
public class StoragePlaceRelinker {

  private final StarmapObjectLocks objectLocks;
  private final LocationRepository locationRepository;
  private final StarmapPlaceRows placeRows;
  private final UexStoragePlaceRows uexStoragePlaceRows;
  private final StarmapObjectMover mover;
  private final AuditRecorder auditRecorder;
  private final CatalogueAdminLiveSync adminLiveSync;
  private final ApplicationEventPublisher events;

  /**
   * An admin's confirmed move, with the state the confirmation showed.
   *
   * @param kind the station's table
   * @param rowId the station
   * @param target the object the place moves to
   * @param storagePlace the station's storage place, with the GUID of the object it stands for
   * @param expectedObjectId the station's link, or {@code null}
   * @param expectedManual whether an admin set that link
   */
  public record Relink(
      @NotNull StarmapPlaceKind kind,
      @NotNull UUID rowId,
      @NotNull SeenStarmapObject target,
      @NotNull SeenStarmapObject storagePlace,
      @Nullable UUID expectedObjectId,
      boolean expectedManual) {}

  /**
   * Moves the place, links the station to its new object by hand, and records one audit event.
   *
   * @param move the confirmed move
   * @return the station's row after the move
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when the station or the
   *     target does not exist
   * @throws BusinessConflictException when the station's place changed meanwhile, one of the two
   *     ids stands for another object of the game, or the target left the game or carries a storage
   *     place
   * @throws ObjectOptimisticLockingFailureException when the station's link changed meanwhile
   */
  @Transactional
  @CacheEvict(cacheNames = CacheConfig.LOCATIONS_CACHE, allEntries = true)
  @NotNull
  public StarmapPlaceLinkDto relink(@NotNull Relink move) {
    Entities.require(placeRows.row(move.kind(), move.rowId()), "UEX location not found");
    StationStoragePlaceRow place = uexStoragePlaceRows.storagePlacesByStation().get(move.rowId());
    if (place == null || !place.getLocationId().equals(move.storagePlace().id())) {
      throw new BusinessConflictException("The storage place of the location changed meanwhile.");
    }
    final UUID placeId = place.getLocationId();
    final UUID targetId = move.target().id();
    List<StarmapObject> objects = objectLocks.lock(List.of(move.storagePlace(), move.target()));
    final StarmapObject object = objects.getFirst();
    final StarmapObject target = objects.getLast();
    if (locationRepository.existsById(targetId)) {
      throw new BusinessConflictException("The starmap object already carries a storage place.");
    }
    if (target.isP4kRetired()) {
      throw new BusinessConflictException("The starmap object is no longer in the game.");
    }
    final UUID previousGuid = object.getP4kUuid();
    final UUID guid = target.getP4kUuid();
    if (!placeRows.manualLink(
        move.kind(),
        move.rowId(),
        targetId,
        true,
        move.expectedObjectId(),
        move.expectedManual())) {
      throw new ObjectOptimisticLockingFailureException(move.kind().getTable(), move.rowId());
    }
    mover.swap(placeId, targetId);
    uexStoragePlaceRows.placeMoved(
        Entities.require(locationRepository.findById(placeId), "Location not found"), move.kind());
    auditRecorder.record(
        CatalogueAuditEventType.CATALOGUE_STORAGE_PLACE_RELINKED,
        placeId,
        place.getName(),
        null,
        AuditDetails.of("guid", guid).with("previousGuid", previousGuid));
    adminLiveSync.starmapChanged();
    adminLiveSync.starmapLinksChanged();
    events.publishEvent(new TravelDataChangedEvent());
    return StarmapPlaceLinkDto.of(
        Entities.require(placeRows.row(move.kind(), move.rowId()), "UEX location not found"),
        object,
        place,
        object);
  }
}
