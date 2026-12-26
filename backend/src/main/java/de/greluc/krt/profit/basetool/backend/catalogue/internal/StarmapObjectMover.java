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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import de.greluc.krt.profit.basetool.backend.catalogue.api.StarmapObjectReassignmentParticipant;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.kernel.UuidArrayLiteral;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Lets a storage place stand for another object of the game while it keeps its id (REQ-P4K-115):
 * the starmap object row of the place takes over the GUID and the game data of the other object's
 * row. Every column that names either row by its id follows ({@link StarmapObjectReference}, {@link
 * StarmapObjectReassignmentParticipant}), and so do the open review cases.
 *
 * <p>The statements bypass the persistence context, so a move flushes before and refreshes the
 * managed starmap objects after; the caller owns the transaction and holds no managed {@link Shop}.
 */
@Component
@RequiredArgsConstructor
class StarmapObjectMover {

  /**
   * The columns of {@code starmap_object} that describe the object of the game: those the P4K
   * import writes, and the surface type, which the database allows on the type of the same object
   * only.
   */
  static final List<String> GAME_COLUMNS =
      List.of(
          "p4k_uuid",
          "class_name",
          "record_path",
          "type",
          "surface_type",
          "parent_id",
          "star_system",
          "position_x",
          "position_y",
          "position_z",
          "hide_in_starmap",
          "name",
          "name_de",
          "obstruction_radius",
          "arrival_radius",
          "adoption_radius",
          "quantum_destination",
          "ignored_as_obstacle",
          "block_travel",
          "largest_ship_size",
          "nav_icon",
          "amenities",
          "affiliation",
          "jurisdiction",
          "jurisdiction_name",
          "jurisdiction_name_de",
          "body_radius",
          "description",
          "description_de",
          "storage_slots",
          "storage_visible_to_player",
          "storage_lawful",
          "storage_impound_location",
          "storage_inventory_id",
          "p4k_value_origins",
          "p4k_synced_at",
          "p4k_seen_run_id",
          "p4k_deleted_at");

  /** The columns of {@code starmap_object} an administrator sets on the row. */
  static final List<String> ADMIN_COLUMNS = List.of("visibility_override", "p4k_hidden_at");

  /** The column that says when the catalogue first listed the object. */
  static final String FIRST_LISTED_COLUMN = "created_at";

  private final EntityManager entityManager;
  private final StarmapObjectRepository objectRepository;
  private final StarmapObjectRedirectRepository redirectRepository;
  private final P4kReviewCaseRepository caseRepository;
  private final List<StarmapObjectReassignmentParticipant> participants;

  /**
   * Moves the GUID and the game data of a new object onto a storage place's row, whose own object
   * left the game (REQ-P4K-116): the row keeps its id and what an administrator set on it, every
   * reference to the new object's row names the place, and that row is deleted, its id kept as an
   * alias of the place.
   *
   * @param placeId the storage place, whose id its starmap object shares
   * @param successorId the new object's row, which carries no storage place
   */
  void absorb(@NotNull UUID placeId, @NotNull UUID successorId) {
    Map<UUID, UUID> targets = Map.of(successorId, placeId);
    caseRepository.repointOpenReferences(P4kKind.STARMAP_OBJECT, targets);
    entityManager.flush();
    entityManager.detach(entityManager.getReference(StarmapObject.class, successorId));
    objectRepository.forgetReferences(successorId, placeId);
    repoint(targets);
    exchange(placeId, successorId, GAME_COLUMNS);
    objectRepository.deleteRow(successorId);
    redirectRepository.alias(successorId, placeId);
    refresh(List.of(placeId));
  }

  /**
   * Lets a storage place and another object trade places (REQ-P4K-117): the place's row keeps its
   * id and takes the other object's GUID, game data, first listing and what an administrator set on
   * it, the other row takes the place's former object, and every reference to one of the objects
   * follows its GUID.
   *
   * @param placeId the storage place, whose id its starmap object shares
   * @param otherId the other object's row, which carries no storage place
   */
  void swap(@NotNull UUID placeId, @NotNull UUID otherId) {
    Map<UUID, UUID> targets = Map.of(placeId, otherId, otherId, placeId);
    caseRepository.repointOpenReferences(P4kKind.STARMAP_OBJECT, targets);
    entityManager.flush();
    repoint(targets);
    exchange(
        placeId,
        otherId,
        Stream.of(GAME_COLUMNS, ADMIN_COLUMNS, List.of(FIRST_LISTED_COLUMN))
            .flatMap(List::stream)
            .toList());
    refresh(List.of(placeId, otherId));
  }

  /**
   * Repoints every reference column, those of the catalogue first.
   *
   * @param targets the new id of each id
   */
  private void repoint(@NotNull Map<UUID, UUID> targets) {
    for (StarmapObjectReference reference : StarmapObjectReference.all()) {
      Query statement =
          entityManager
              .createNativeQuery(reference.repointStatement())
              .setParameter("ids", UuidArrayLiteral.of(targets.keySet()))
              .setParameter("targets", UuidArrayLiteral.of(targets.values()));
      if (reference.isAttested()) {
        statement
            .setParameter("digests", digests(targets.keySet()))
            .setParameter("targetDigests", digests(targets.values()));
      }
      statement.executeUpdate();
    }
    participants.forEach(participant -> participant.reassignStarmapObjects(targets));
  }

  /**
   * Lets two rows trade the values of some columns in one statement, which the deferrable unique
   * constraint on {@code p4k_uuid} checks at its end.
   *
   * @param first one row
   * @param second the other row
   * @param columns the columns
   */
  private void exchange(
      @NotNull UUID first, @NotNull UUID second, @NotNull @Unmodifiable List<String> columns) {
    entityManager
        .createNativeQuery(
            "UPDATE starmap_object t SET "
                + columns.stream()
                    .map(column -> column + " = o." + column)
                    .collect(Collectors.joining(", "))
                + ", version = t.version + 1, updated_at = CURRENT_TIMESTAMP"
                + " FROM starmap_object o"
                + " WHERE (t.id = :first AND o.id = :second)"
                + " OR (t.id = :second AND o.id = :first)")
        .setParameter("first", first)
        .setParameter("second", second)
        .executeUpdate();
  }

  /**
   * Reloads the managed starmap objects the statements wrote.
   *
   * @param ids the objects whose rows or references changed
   */
  private void refresh(@NotNull Collection<UUID> ids) {
    new ArrayList<>(objectRepository.findWithDependants(ids)).forEach(entityManager::refresh);
  }

  /**
   * Renders the digests an attestation keeps of some ids as one PostgreSQL array literal.
   *
   * @param ids the ids
   * @return the array literal
   */
  @NotNull
  private static String digests(@NotNull Collection<UUID> ids) {
    return ids.stream().map(P4kValueOrigins::digestOf).collect(Collectors.joining(",", "{", "}"));
  }
}
