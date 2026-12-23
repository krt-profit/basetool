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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationReferenceDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStarmapObjectDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStorageRegistration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Opens a review case for every starmap object with an offered storage place whose player storage
 * the game no longer offers (REQ-P4K-088): the object left a complete starmap catalogue, or it has
 * neither a registration of its own nor a redirect to a known object, or its own registration is
 * hidden from players or holds impounded goods. It runs only when the catalogue states the
 * registrations completely, and an APPLY closes the cases it no longer finds; a partial starmap
 * catalogue settles only the objects it lists.
 */
@Component
@RequiredArgsConstructor
public class P4kStoragePlaceReview {

  /** The kind the cases belong to. */
  private static final P4kKind KIND = P4kKind.STARMAP_OBJECT;

  /** The reason this review owns. */
  private static final P4kReviewReason REASON = P4kReviewReason.STORAGE_REGISTRATION_GONE;

  private final LocationRepository locationRepository;
  private final P4kRunResolvedCases runResolvedCases;

  /**
   * Reviews the offered storage places against the catalogue's registrations.
   *
   * @param tree the starmap tree after the run's reconciliation and linking
   * @param records the catalogue's starmap objects
   * @param objectsComplete whether the catalogue lists the starmap objects completely, so an object
   *     it does not list left the game files
   * @param context the run
   */
  public void review(
      @NotNull P4kStarmapTree tree,
      @NotNull List<P4kStarmapObjectDto> records,
      boolean objectsComplete,
      @NotNull P4kImportContext context) {
    Map<UUID, P4kStarmapObjectDto> recordByGuid = new HashMap<>();
    for (P4kStarmapObjectDto record : records) {
      UUID guid = record.parsedGuid();
      if (guid != null) {
        recordByGuid.putIfAbsent(guid, record);
      }
    }
    Map<UUID, StarmapObject> objectById = new HashMap<>();
    for (StarmapObject object : tree.all()) {
      UUID id = object.getId();
      if (id != null) {
        objectById.put(id, object);
      }
    }
    for (LocationReferenceDto place : locationRepository.findAllReference()) {
      StarmapObject object = objectById.get(place.id());
      if (object == null) {
        continue;
      }
      P4kStarmapObjectDto record = recordByGuid.get(object.getP4kUuid());
      if (record == null ? objectsComplete : !offersStorage(record, tree)) {
        context
            .getReport()
            .review(
                KIND,
                new PlaceRecord(object, place.name()),
                object.getP4kUuid(),
                REASON,
                place.id());
      }
    }
    if (context.isApply()) {
      runResolvedCases.settleRun(KIND, List.of(REASON), records, objectsComplete, context);
    }
  }

  /**
   * Whether the game offers players storage at an object: through a redirect to a known object, or
   * through a registration of its own players can use.
   *
   * @param record the object's catalogue record
   * @param tree the starmap tree, which knows every redirect target the run can link
   * @return {@code true} when the object offers storage
   */
  @Contract(pure = true)
  static boolean offersStorage(@NotNull P4kStarmapObjectDto record, @NotNull P4kStarmapTree tree) {
    UUID inventory = record.parsedStorageInventoryGuid();
    if (inventory != null && tree.object(inventory) != null) {
      return true;
    }
    P4kStorageRegistration storage = record.storage().value();
    return storage != null && storage.offeredToPlayers();
  }

  /**
   * A starmap object as the record of its storage case: the object's identity, named by its storage
   * place, whose name is curated and no game text.
   *
   * @param object the object
   * @param place the place's name
   */
  private record PlaceRecord(@NotNull StarmapObject object, @NotNull String place)
      implements P4kRecord {

    @Override
    public @NotNull String guid() {
      return object.getP4kUuid().toString();
    }

    @Override
    public @Nullable String className() {
      return object.getClassName();
    }

    @Override
    public @Nullable String recordPath() {
      return object.getRecordPath();
    }

    @Override
    public @NotNull P4kLocalisedText name() {
      return P4kLocalisedText.unattested(null, place, null);
    }
  }
}
