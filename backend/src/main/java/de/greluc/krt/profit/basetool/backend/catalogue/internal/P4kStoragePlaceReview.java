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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStarmapObjectDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStorageRegistration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Opens a review case for every starmap object with an offered storage place that left the game or
 * no longer offers player storage (REQ-P4K-088). The two are separate findings, so an admin's
 * answer to one does not silence the other: the object left a complete starmap catalogue, or it has
 * neither a registration of its own nor a redirect to a known object, or its own registration is
 * hidden from players or holds impounded goods. A catalogue that does not state the registrations
 * completely tells only which objects left the game. A place whose object did is checked against
 * the new object it follows its station to, and raises no second case beside its station's
 * (REQ-P4K-116). An APPLY closes the cases it no longer finds among the objects it could check or
 * that carry no offered place.
 */
@Component
@RequiredArgsConstructor
public class P4kStoragePlaceReview {

  /** The kind the cases belong to. */
  private static final P4kKind KIND = P4kKind.STARMAP_OBJECT;

  /** The reason of an object the game has without player storage. */
  private static final P4kReviewReason NO_STORAGE = P4kReviewReason.STORAGE_REGISTRATION_GONE;

  /** The reason of an object that left the game. */
  private static final P4kReviewReason NO_OBJECT = P4kReviewReason.STORAGE_PLACE_OBJECT_GONE;

  private final LocationRepository locationRepository;
  private final P4kRunResolvedCases runResolvedCases;

  /**
   * Reviews the offered storage places against the catalogue's registrations.
   *
   * @param tree the starmap tree after the run's reconciliation and linking
   * @param catalogue the catalogue
   * @param absence the objects that left the game
   * @param places what the run's links mean for the storage places
   * @param context the run
   */
  void review(
      @NotNull P4kStarmapTree tree,
      @NotNull P4kCatalogue catalogue,
      @NotNull P4kStarmapAbsence absence,
      @NotNull P4kStarmapLinker.StoragePlaces places,
      @NotNull P4kImportContext context) {
    Map<UUID, P4kStarmapObjectDto> recordByGuid = new HashMap<>();
    for (P4kStarmapObjectDto record : catalogue.starmapObjects()) {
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
    places.moves().forEach(move -> objectById.put(move.placeId(), move.successor()));
    boolean storageStated = catalogue.head().isComplete(P4kCatalogue.STORAGE_REGISTRATIONS);
    Set<P4kRunResolvedCases.Found> found = new HashSet<>();
    Set<UUID> offered = new HashSet<>();
    for (LocationReferenceDto place : locationRepository.findAllReference()) {
      StarmapObject object = objectById.get(place.id());
      if (object == null) {
        continue;
      }
      UUID guid = Objects.requireNonNull(context.getRows().p4kUuid(object));
      offered.add(guid);
      if (places.reviewed().contains(place.id())) {
        continue;
      }
      P4kStarmapObjectDto record = recordByGuid.get(guid);
      boolean lost =
          record == null
              ? absence.gone().contains(guid)
              : storageStated && isStorageRead(record) && !offersStorage(record, tree);
      if (lost) {
        P4kReviewReason reason = record == null ? NO_OBJECT : NO_STORAGE;
        found.add(new P4kRunResolvedCases.Found(guid, reason));
        context
            .getReport()
            .review(
                KIND,
                new P4kStoragePlaceRecord(object, place.name(), context.getRows()),
                guid,
                reason,
                place.id());
      }
    }
    if (context.isApply()) {
      runResolvedCases.settleWithin(
          KIND,
          List.of(NO_OBJECT),
          found,
          guid -> !offered.contains(guid) || recordByGuid.containsKey(guid) || absence.complete(),
          context.getNow());
      runResolvedCases.settleWithin(
          KIND,
          List.of(NO_STORAGE),
          found,
          guid -> {
            if (!offered.contains(guid)) {
              return true;
            }
            P4kStarmapObjectDto record = recordByGuid.get(guid);
            return record == null
                ? absence.complete()
                : storageStated && (isStorageRead(record) || offersStorage(record, tree));
          },
          context.getNow());
    }
  }

  /**
   * Whether the catalogue tells whether an object has a storage of its own and a redirect.
   *
   * @param record the object's catalogue record
   * @return {@code false} when it states either and cannot give it
   */
  @Contract(pure = true)
  private static boolean isStorageRead(@NotNull P4kStarmapObjectDto record) {
    return !record.storage().keepsStored() && !record.storageInventoryGuid().keepsStored();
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
}
