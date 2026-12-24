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

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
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
   * Deletes the whole port trees of some ship types; a bulk delete, so it runs before their new
   * trees are inserted.
   *
   * @param shipTypeIds the ship types; never empty
   * @return the ports deleted
   */
  @Modifying(flushAutomatically = true)
  @Query("DELETE FROM ShipTypeLoadoutPort p WHERE p.shipTypeId IN :shipTypeIds")
  int deleteTrees(@Param("shipTypeIds") Collection<UUID> shipTypeIds);

  /**
   * Deletes the port trees of every ship type a complete loadouts kind no longer lists.
   *
   * @param shipTypeIds the ship types the run stored a tree for; never empty
   * @return the ports deleted
   */
  @Modifying(flushAutomatically = true)
  @Query("DELETE FROM ShipTypeLoadoutPort p WHERE p.shipTypeId NOT IN :shipTypeIds")
  int deleteTreesExcept(@Param("shipTypeIds") Collection<UUID> shipTypeIds);
}
