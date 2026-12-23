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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SelectableGameItemJpql;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Reads the quantum drives with the values of the travel-time model. */
@org.springframework.stereotype.Repository
interface QuantumDriveRepository extends Repository<GameItem, UUID> {

  /**
   * Reads every item of a type as a quantum drive. Type, subtype and size are those of the game
   * files, and the Wiki's where the game files state none.
   *
   * @param type the item type of a quantum drive
   * @return the drives, ordered by id
   */
  @Query(
      "SELECT new de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveFacts("
          + "gi.id, COALESCE(gi.p4kSubType, gi.wikiSubType), COALESCE(gi.p4kSize, gi.sizeClass),"
          + " (CASE WHEN "
          + SelectableGameItemJpql.SELECTABLE_ITEM
          + "THEN TRUE ELSE FALSE END), speed.baseValue, engage.factValue, one.factValue,"
          + " two.factValue, spool.factValue, cooldown.factValue) FROM GameItem gi"
          + " LEFT JOIN GameItemStat speed"
          + " ON speed.gameItem = gi AND speed.property = QUANTUM_SPEED"
          + " LEFT JOIN GameItemFactValue engage"
          + " ON engage.gameItem = gi AND engage.fact = QUANTUM_ENGAGE_SPEED"
          + " LEFT JOIN GameItemFactValue one"
          + " ON one.gameItem = gi AND one.fact = QUANTUM_STAGE_ONE_ACCEL_RATE"
          + " LEFT JOIN GameItemFactValue two"
          + " ON two.gameItem = gi AND two.fact = QUANTUM_STAGE_TWO_ACCEL_RATE"
          + " LEFT JOIN GameItemFactValue spool"
          + " ON spool.gameItem = gi AND spool.fact = QUANTUM_SPOOL_UP_TIME"
          + " LEFT JOIN GameItemFactValue cooldown"
          + " ON cooldown.gameItem = gi AND cooldown.fact = QUANTUM_COOLDOWN_TIME"
          + " WHERE COALESCE(gi.p4kType, gi.wikiType) = :type ORDER BY gi.id")
  List<QuantumDriveFacts> findAllOfType(@Param("type") String type);
}
