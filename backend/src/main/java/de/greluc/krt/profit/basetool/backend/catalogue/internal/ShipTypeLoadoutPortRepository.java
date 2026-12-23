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

  /**
   * Whether the import stored a port tree for a ship type.
   *
   * @param shipTypeId the ship type
   * @return {@code true} when the type has at least one port
   */
  boolean existsByShipTypeId(UUID shipTypeId);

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
