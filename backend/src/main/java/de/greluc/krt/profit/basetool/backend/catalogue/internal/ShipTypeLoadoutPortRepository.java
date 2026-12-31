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

import jakarta.persistence.QueryHint;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.hibernate.jpa.HibernateHints;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** Spring Data repository for the ship types' loadout port trees (REQ-P4K-040). */
@Repository
public interface ShipTypeLoadoutPortRepository extends JpaRepository<ShipTypeLoadoutPort, UUID> {

  /**
   * Reads the port tree of one ship type.
   *
   * @param shipTypeId the ship type
   * @return its ports in no particular order, empty when it has no tree
   */
  List<ShipTypeLoadoutPort> findByShipTypeId(UUID shipTypeId);

  /** The stored purpose of one cargo grid. */
  interface StoredPurpose {

    /**
     * Returns the ship type.
     *
     * @return its id
     */
    UUID getShipTypeId();

    /**
     * Returns the port's place: the positions from the top level down to it, joined by dots.
     *
     * @return the place
     */
    String getPath();

    /**
     * Returns the GUID of the item the port holds.
     *
     * @return the GUID, or {@code null}
     */
    UUID getItemGuid();

    /**
     * Returns the {@code CargoPurpose} constant.
     *
     * @return the constant's name
     */
    String getPurpose();
  }

  /**
   * Reads every stored cargo purpose with the place of its port.
   *
   * @return one row per port with a purpose, in no particular order
   */
  @Query(
      nativeQuery = true,
      value =
          """
          WITH RECURSIVE place AS (
              SELECT p.ship_type_id, p.item_guid, p.cargo_purpose, p.parent_id,
                     p.position::text AS path
                FROM ship_type_loadout_port p
               WHERE p.cargo_purpose IS NOT NULL
              UNION ALL
              SELECT c.ship_type_id, c.item_guid, c.cargo_purpose, p.parent_id,
                     p.position::text || '.' || c.path
                FROM place c
                JOIN ship_type_loadout_port p ON p.id = c.parent_id
          )
          SELECT ship_type_id AS "shipTypeId", path AS "path", item_guid AS "itemGuid",
                 cargo_purpose AS "purpose"
            FROM place
           WHERE parent_id IS NULL
          """)
  List<StoredPurpose> findPurposes();

  /**
   * Whether the import stored a port tree for a ship type.
   *
   * @param shipTypeId the ship type
   * @return {@code true} when the type has at least one port
   */
  boolean existsByShipTypeId(UUID shipTypeId);

  /**
   * Reads the ship types that have a stored tree.
   *
   * @return each owner once
   */
  @Query("SELECT DISTINCT p.shipTypeId FROM ShipTypeLoadoutPort p")
  List<UUID> findShipTypeIds();

  /**
   * Lists those of some ship types the import stored a port tree for.
   *
   * @param shipTypeIds the ship types
   * @return the types with at least one port
   */
  @Query("SELECT DISTINCT p.shipTypeId FROM ShipTypeLoadoutPort p WHERE p.shipTypeId IN :ids")
  List<UUID> findShipTypesWithTree(@Param("ids") Collection<UUID> shipTypeIds);

  /**
   * Reads the port trees of some ship types, whose rows a flush does not check for changes.
   *
   * @param shipTypeIds the ship types
   * @return their ports in no particular order, to be read only
   */
  @QueryHints(@QueryHint(name = HibernateHints.HINT_READ_ONLY, value = "true"))
  List<ShipTypeLoadoutPort> findByShipTypeIdIn(Collection<UUID> shipTypeIds);

  /**
   * Reads every port taking the item type and at most one other port per tree. The latter
   * distinguishes a tree without a matching port from a ship type with no tree.
   *
   * @param shipTypeIds the ship types
   * @param type the item type in lower case, without a subtype
   * @return the candidate ports and evidence of each tree, in no particular order
   */
  @QueryHints(@QueryHint(name = HibernateHints.HINT_READ_ONLY, value = "true"))
  @Query(
      value =
          """
          SELECT port.* FROM ship_type_loadout_port port
          WHERE port.id IN (
            SELECT DISTINCT ON (
              p.ship_type_id,
              CASE WHEN EXISTS (
                SELECT 1 FROM unnest(p.types) AS taken
                WHERE lower(split_part(taken, '.', 1)) = :type
              ) THEN p.id END
            ) p.id
            FROM ship_type_loadout_port p
            WHERE p.ship_type_id IN :ids
          )
          """,
      nativeQuery = true)
  List<ShipTypeLoadoutPort> findCandidatesTaking(
      @Param("ids") Collection<UUID> shipTypeIds, @Param("type") String type);

  /**
   * Finds the ship types whose port tree has a port for an item type. A ship type without a tree
   * counts when UEX flags it quantum capable.
   *
   * @param type the item type in lower case, without a subtype
   * @return the ship types
   */
  @Query(
      value =
          """
          SELECT s.id FROM ship_type s
          WHERE CASE
            WHEN EXISTS (SELECT 1 FROM ship_type_loadout_port p WHERE p.ship_type_id = s.id)
            THEN EXISTS (
              SELECT 1 FROM ship_type_loadout_port p, unnest(p.types) AS taken
              WHERE p.ship_type_id = s.id AND lower(split_part(taken, '.', 1)) = :type)
            ELSE coalesce(s.is_quantum_capable, FALSE) END
          """,
      nativeQuery = true)
  List<UUID> findShipTypesTaking(@Param("type") String type);

  /**
   * Deletes the whole port trees of some ship types; a bulk delete, so it runs before their new
   * trees are inserted.
   *
   * @param shipTypeIds the ship types; never empty
   * @return the ports deleted
   */
  @Modifying(flushAutomatically = true)
  @Query("DELETE FROM ShipTypeLoadoutPort p WHERE p.shipTypeId IN :shipTypeIds")
  int deleteTrees(@Param("shipTypeIds") Collection<UUID> shipTypeIds);
}
