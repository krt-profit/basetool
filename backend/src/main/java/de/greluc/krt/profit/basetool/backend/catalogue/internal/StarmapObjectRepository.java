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

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Reads and stores the P4K starmap objects (REQ-P4K-034). */
public interface StarmapObjectRepository extends JpaRepository<StarmapObject, UUID> {

  /**
   * The objects a storage place could be proposed on (REQ-P4K-086), placed or not, without those
   * that carry a storage place and those with a dismissed proposal: an object a live city or space
   * station links to, or one no city or space station links to with a registration of its own that
   * players see and that holds no impounded goods, no other object's storage in use and no ancestor
   * with a registration of its own.
   */
  String STORAGE_PROPOSAL_CANDIDATES =
      """
      SELECT o.* FROM starmap_object o
      WHERE (EXISTS (
              SELECT 1 FROM city c WHERE c.starmap_object_id = o.id AND c.is_available_live)
          OR EXISTS (
              SELECT 1 FROM space_station s
              WHERE s.starmap_object_id = o.id AND s.is_available_live)
          OR (o.storage_slots IS NOT NULL
            AND o.storage_inventory_id IS NULL
            AND o.storage_visible_to_player IS NOT FALSE
            AND o.storage_impound_location IS NOT TRUE
            AND NOT EXISTS (
              WITH RECURSIVE ancestor (id, parent_id, storage_slots) AS (
                SELECT p.id, p.parent_id, p.storage_slots FROM starmap_object p
                WHERE p.id = o.parent_id
                UNION
                SELECT p.id, p.parent_id, p.storage_slots FROM starmap_object p
                JOIN ancestor a ON p.id = a.parent_id)
              SELECT 1 FROM ancestor WHERE ancestor.storage_slots IS NOT NULL)
            AND NOT EXISTS (SELECT 1 FROM city c WHERE c.starmap_object_id = o.id)
            AND NOT EXISTS (SELECT 1 FROM space_station s WHERE s.starmap_object_id = o.id)))
        AND NOT EXISTS (
          SELECT 1 FROM location l WHERE l.id = o.id)
        AND NOT EXISTS (
          SELECT 1 FROM starmap_storage_proposal_dismissal d WHERE d.starmap_object_id = o.id)
      """;

  /**
   * Reads every object a storage place could be proposed on; the caller applies the placement rule
   * of a proposal (REQ-P4K-086).
   *
   * @return the candidates, placed or not
   */
  @Query(value = STORAGE_PROPOSAL_CANDIDATES, nativeQuery = true)
  List<StarmapObject> findStorageProposalCandidates();

  /**
   * Whether a storage place could be proposed on an object, placement aside.
   *
   * @param id the object
   * @return {@code true} when the object is one of {@link #findStorageProposalCandidates()}
   */
  @Query(
      value = "SELECT EXISTS (" + STORAGE_PROPOSAL_CANDIDATES + " AND o.id = :id)",
      nativeQuery = true)
  boolean isStorageProposalCandidate(@Param("id") UUID id);

  /**
   * Records an admin's final dismissal of the storage-place proposal on an object (REQ-P4K-086).
   *
   * @param id the object
   * @return {@code 1} when this call recorded it, {@code 0} when it was recorded already
   */
  @Modifying
  @Query(
      value =
          """
          INSERT INTO starmap_storage_proposal_dismissal (starmap_object_id) VALUES (:id)
          ON CONFLICT (starmap_object_id) DO NOTHING
          """,
      nativeQuery = true)
  int dismissStorageProposal(@Param("id") UUID id);

  /**
   * Reads and locks a set of objects until the transaction ends.
   *
   * @param ids the object ids; never empty
   * @return the objects that exist
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT o FROM StarmapObject o WHERE o.id IN :ids ORDER BY o.id")
  List<StarmapObject> lockByIdIn(@Param("ids") Collection<UUID> ids);

  /**
   * Clears an object's references to another one.
   *
   * @param id the object
   * @param other the object it may name as its parent or as its storage inventory
   * @return {@code 1} when the object exists
   */
  @Modifying
  @Query(
      value =
          """
          UPDATE starmap_object SET parent_id = NULLIF(parent_id, :other),
            storage_inventory_id = NULLIF(storage_inventory_id, :other)
          WHERE id = :id
          """,
      nativeQuery = true)
  int forgetReferences(@Param("id") UUID id, @Param("other") UUID other);

  /**
   * Deletes the row of an object another row took over; the caller moved its references before.
   *
   * @param id the object
   * @return {@code 1} when the row existed
   */
  @Modifying
  @Query(value = "DELETE FROM starmap_object WHERE id = :id", nativeQuery = true)
  int deleteRow(@Param("id") UUID id);

  /**
   * Finds a set of objects and those that name one of them as their parent or storage inventory.
   *
   * @param ids the objects; never empty
   * @return the objects and their dependants
   */
  @Query(
      """
      SELECT o FROM StarmapObject o
      WHERE o.id IN :ids OR o.parentId IN :ids OR o.storageInventoryId IN :ids
      """)
  List<StarmapObject> findWithDependants(@Param("ids") Collection<UUID> ids);

  /**
   * Finds an object by its P4K GUID.
   *
   * @param p4kUuid the GUID
   * @return the object, if imported
   */
  Optional<StarmapObject> findByP4kUuid(UUID p4kUuid);

  /**
   * Finds objects by their GUIDs in the game files.
   *
   * @param p4kUuids the GUIDs
   * @return the known objects
   */
  List<StarmapObject> findByP4kUuidIn(Collection<UUID> p4kUuids);

  /**
   * Finds the objects of a set of ids.
   *
   * @param ids the ids
   * @return the objects found
   */
  List<StarmapObject> findByIdIn(Collection<UUID> ids);

  /**
   * Finds the objects of a set of ids and every object above them in the starmap tree.
   *
   * @param ids the ids
   * @return the objects found
   */
  @Query(
      value =
          """
          WITH RECURSIVE branch (id, parent_id) AS (
            SELECT o.id, o.parent_id FROM starmap_object o WHERE o.id IN (:ids)
            UNION
            SELECT p.id, p.parent_id FROM starmap_object p JOIN branch b ON p.id = b.parent_id)
          SELECT o.* FROM starmap_object o JOIN branch b ON b.id = o.id
          """,
      nativeQuery = true)
  List<StarmapObject> findWithAncestors(@Param("ids") Collection<UUID> ids);

  /**
   * Finds the objects whose storage one of a set of objects holds (REQ-P4K-083).
   *
   * @param inventoryIds the objects holding the storage
   * @return the objects that use their storage
   */
  List<StarmapObject> findByStorageInventoryIdIn(Collection<UUID> inventoryIds);

  /**
   * Reads the source names of a set of locations: the P4K names of the starmap object a place
   * stands for, and the UEX name of its city, else its space station (REQ-P4K-037).
   *
   * @param ids the locations
   * @return {@code [locationId, name, nameDe, uexName]} tuples, one per location
   */
  @Query(
      value =
          """
          SELECT l.id, so.name, so.name_de, COALESCE(c.name, s.name) FROM location l
          JOIN starmap_object so ON so.id = l.id
          LEFT JOIN city c ON c.id = l.city_id
          LEFT JOIN space_station s ON s.id = l.space_station_id
          WHERE l.id IN (:ids)
          """,
      nativeQuery = true)
  List<Object[]> findSourceNamesOfLocations(@Param("ids") Collection<UUID> ids);

  /**
   * Pages the objects for the admin list, filtered by star system folder, type and a fragment of
   * the class name or either name compared without blanks, each filter skipped when {@code null}.
   *
   * @param starSystem the star system folder, lower-case, or {@code null}
   * @param type the type, lower-case, or {@code null}
   * @param pattern a lower-case {@code LIKE} pattern without blanks and with escaped wildcards, or
   *     {@code null}
   * @param pageable the page and its sort
   * @return the page of objects
   */
  @Query(
      value =
          """
          SELECT o FROM StarmapObject o
          WHERE (cast(:starSystem as string) IS NULL
                 OR LOWER(o.starSystem) = cast(:starSystem as string))
            AND (cast(:type as string) IS NULL OR LOWER(o.type) = cast(:type as string))
            AND (cast(:pattern as string) IS NULL
                 OR REPLACE(LOWER(o.className), ' ', '') LIKE cast(:pattern as string) ESCAPE '\\'
                 OR REPLACE(LOWER(o.name), ' ', '') LIKE cast(:pattern as string) ESCAPE '\\'
                 OR REPLACE(LOWER(o.nameDe), ' ', '') LIKE cast(:pattern as string) ESCAPE '\\')
          """,
      countQuery =
          """
          SELECT COUNT(o) FROM StarmapObject o
          WHERE (cast(:starSystem as string) IS NULL
                 OR LOWER(o.starSystem) = cast(:starSystem as string))
            AND (cast(:type as string) IS NULL OR LOWER(o.type) = cast(:type as string))
            AND (cast(:pattern as string) IS NULL
                 OR REPLACE(LOWER(o.className), ' ', '') LIKE cast(:pattern as string) ESCAPE '\\'
                 OR REPLACE(LOWER(o.name), ' ', '') LIKE cast(:pattern as string) ESCAPE '\\'
                 OR REPLACE(LOWER(o.nameDe), ' ', '') LIKE cast(:pattern as string) ESCAPE '\\')
          """)
  Page<StarmapObject> search(
      @Param("starSystem") @Nullable String starSystem,
      @Param("type") @Nullable String type,
      @Param("pattern") @Nullable String pattern,
      Pageable pageable);
}
