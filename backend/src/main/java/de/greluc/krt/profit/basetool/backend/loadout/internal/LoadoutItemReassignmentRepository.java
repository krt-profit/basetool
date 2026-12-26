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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Repoints the item references of the loadouts during an atomic item merge (REQ-LOADOUT-020). The
 * updates leave the persistence context alone: the merge keeps working with its managed items.
 */
interface LoadoutItemReassignmentRepository extends Repository<Loadout, UUID> {

  /** The loadouts aliased {@code l} that name an item. */
  String NAMING =
      """
      FROM ship_loadout l
      WHERE l.paint_item_id = :itemId
         OR EXISTS (SELECT 1 FROM ship_loadout_entry e
                    WHERE e.loadout_id = l.id AND e.item_id = :itemId)
      """;

  /**
   * Locks the loadouts that name an item, before their entries, as a save does. One that another
   * transaction holds is left out instead of waited for.
   *
   * @param itemId the item
   * @return the locked loadouts
   */
  @Query(
      value = "SELECT l.id " + NAMING + " ORDER BY l.id FOR UPDATE OF l SKIP LOCKED",
      nativeQuery = true)
  List<UUID> lockFreeNaming(@Param("itemId") UUID itemId);

  /**
   * Counts the loadouts that name an item, locked or not.
   *
   * @param itemId the item
   * @return the number of loadouts
   */
  @Query(value = "SELECT count(*) " + NAMING, nativeQuery = true)
  long countNaming(@Param("itemId") UUID itemId);

  /**
   * Raises the equipment counter of some loadouts.
   *
   * @param ids the locked loadouts; never empty
   */
  @Modifying(flushAutomatically = true)
  @Query(
      value =
          """
          UPDATE ship_loadout SET equipment_version = equipment_version + 1 WHERE id IN (:ids)
          """,
      nativeQuery = true)
  void raiseVersions(@Param("ids") Collection<UUID> ids);

  /**
   * Moves the entries of an item onto another one.
   *
   * @param retiredId the item that goes
   * @param survivorId the item that stays
   * @return the entries moved
   */
  @Modifying(flushAutomatically = true)
  @Query(
      value = "UPDATE ship_loadout_entry SET item_id = :survivorId WHERE item_id = :retiredId",
      nativeQuery = true)
  int moveEntries(@Param("retiredId") UUID retiredId, @Param("survivorId") UUID survivorId);

  /**
   * Moves the paints of an item onto another one.
   *
   * @param retiredId the paint that goes
   * @param survivorId the paint that stays
   * @return the loadouts repainted
   */
  @Modifying(flushAutomatically = true)
  @Query(
      value =
          "UPDATE ship_loadout SET paint_item_id = :survivorId WHERE paint_item_id = :retiredId",
      nativeQuery = true)
  int movePaints(@Param("retiredId") UUID retiredId, @Param("survivorId") UUID survivorId);

  /**
   * Lists which of the given items a loadout names.
   *
   * @param ids the items asked about; never empty
   * @return the named ones
   */
  @Query(
      value =
          """
          SELECT item_id FROM ship_loadout_entry WHERE item_id IN (:ids)
          UNION SELECT paint_item_id FROM ship_loadout WHERE paint_item_id IN (:ids)
          """,
      nativeQuery = true)
  List<UUID> referenced(@Param("ids") Collection<UUID> ids);
}
