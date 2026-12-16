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

/** Spring Data repository for the items' own loadout port trees (REQ-P4K-101). */
@Repository
public interface GameItemLoadoutPortRepository extends JpaRepository<GameItemLoadoutPort, UUID> {

  /**
   * Reads the port tree of one item.
   *
   * @param ownerItemId the item
   * @return its ports in no particular order, empty when it has no tree
   */
  List<GameItemLoadoutPort> findByOwnerItemId(UUID ownerItemId);

  /**
   * Reads the items that have a stored tree.
   *
   * @return each owner once
   */
  @Query("SELECT DISTINCT p.ownerItemId FROM GameItemLoadoutPort p")
  List<UUID> findOwnerItemIds();

  /**
   * Reads the names of the catalogue items some ports hold.
   *
   * @param itemIds the items; never empty
   * @return one entry per item found
   */
  @Query("SELECT g.id AS id, g.name AS name FROM GameItem g WHERE g.id IN :itemIds")
  List<ItemName> findItemNames(@Param("itemIds") Collection<UUID> itemIds);

  /** The name of a catalogue item as {@link #findItemNames} reads it. */
  interface ItemName {

    /**
     * Returns the item.
     *
     * @return the item's id
     */
    UUID getId();

    /**
     * Returns the item's name.
     *
     * @return the name
     */
    String getName();
  }

  /**
   * Deletes the whole port trees of some items; a bulk delete, so it runs before their new trees
   * are inserted.
   *
   * @param ownerItemIds the items; never empty
   * @return the ports deleted
   */
  @Modifying(flushAutomatically = true)
  @Query("DELETE FROM GameItemLoadoutPort p WHERE p.ownerItemId IN :ownerItemIds")
  int deleteTrees(@Param("ownerItemIds") Collection<UUID> ownerItemIds);
}
