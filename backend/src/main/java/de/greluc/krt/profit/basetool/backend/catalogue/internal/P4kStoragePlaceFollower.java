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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Lets the storage places follow their stations: a place whose object left the game moves to a new
 * GUID (REQ-P4K-116), and a place takes the city and the space station on its object that it lacks
 * (REQ-P4K-036). It reports each step; an APPLY makes them and records one audit event per move.
 */
@Component
@RequiredArgsConstructor
class P4kStoragePlaceFollower {

  private final StarmapObjectMover mover;
  private final UexStoragePlaceRows uexStoragePlaceRows;
  private final AuditRecorder auditRecorder;

  /**
   * A storage place whose object left the game and the only new object its station matches.
   *
   * @param placeId the storage place
   * @param name its curated name
   * @param object the starmap object row it shares its id with
   * @param successor the new object
   */
  record Move(
      @NotNull UUID placeId,
      @NotNull String name,
      @NotNull StarmapObject object,
      @NotNull StarmapObject successor) {}

  /**
   * Reports what the run's links mean for the storage places and, on APPLY, makes it so.
   *
   * @param places the moves and the new references
   * @param tree the starmap tree after the run's reconciliation
   * @param context the run, which learns the row each new object sits on
   */
  void follow(
      @NotNull P4kStarmapLinker.StoragePlaces places,
      @NotNull P4kStarmapTree tree,
      @NotNull P4kImportContext context) {
    Map<UUID, StarmapObject> objectByPlace = new HashMap<>();
    for (StarmapObject object : tree.all()) {
      UUID id = object.getId();
      if (id != null) {
        objectByPlace.put(id, object);
      }
    }
    places.moves().forEach(move -> objectByPlace.put(move.placeId(), move.successor()));
    for (UexStoragePlaceRows.NewReference reference : places.references()) {
      StarmapPlaceRow previous = reference.previous();
      context
          .getReport()
          .changed(
              P4kKind.STARMAP_OBJECT,
              new P4kStoragePlaceRecord(
                  Objects.requireNonNull(objectByPlace.get(reference.placeId())),
                  reference.placeName()),
              reference.row().kind() == StarmapPlaceKind.CITY
                  ? P4kReportColumns.PLACE_CITY
                  : P4kReportColumns.PLACE_SPACE_STATION,
              previous == null ? null : previous.name(),
              reference.row().name());
    }
    move(places.moves(), context);
    if (context.isApply()) {
      uexStoragePlaceRows.write(places.references());
    }
  }

  /**
   * Reports the moves and, on APPLY, makes them.
   *
   * @param moves the moves
   * @param context the run, which learns the row each new object sits on
   */
  private void move(@NotNull Collection<Move> moves, @NotNull P4kImportContext context) {
    for (Move move : moves) {
      UUID previous = move.object().getP4kUuid();
      UUID guid = move.successor().getP4kUuid();
      context
          .getReport()
          .changed(
              P4kKind.STARMAP_OBJECT,
              new P4kStoragePlaceRecord(move.successor(), move.name()),
              P4kReportColumns.P4K_UUID,
              previous.toString(),
              guid.toString());
      if (context.isApply()) {
        mover.absorb(move.placeId(), Objects.requireNonNull(move.successor().getId()));
        auditRecorder.record(
            CatalogueAuditEventType.CATALOGUE_STORAGE_PLACE_GUID_MOVED,
            move.placeId(),
            move.name(),
            null,
            AuditDetails.of("guid", guid).with("previousGuid", previous));
      }
      context.moved(P4kKind.STARMAP_OBJECT, guid, move.object());
    }
  }
}
