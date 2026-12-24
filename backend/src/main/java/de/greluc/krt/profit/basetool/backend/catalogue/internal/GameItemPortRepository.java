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
import org.jetbrains.annotations.NotNull;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Reads and stores the ports the items' definitions declare (REQ-P4K-112). */
public interface GameItemPortRepository extends JpaRepository<GameItemPort, GameItemPort.Key> {

  /**
   * Reads the ports of one item.
   *
   * @param gameItemId the item
   * @return its ports in no particular order
   */
  @NotNull
  List<GameItemPort> findByGameItemId(@NotNull UUID gameItemId);

  /**
   * Deletes every port of some items in one statement.
   *
   * @param gameItemIds the items whose ports go; never empty
   * @return the number of deleted rows
   */
  @Modifying(flushAutomatically = true)
  @Query("DELETE FROM GameItemPort p WHERE p.gameItemId IN :gameItemIds")
  int deleteByItems(@Param("gameItemIds") @NotNull Collection<UUID> gameItemIds);

  /**
   * Counts the game items that carry at least one stored port.
   *
   * @return the number of distinct items with a {@code game_item_port} row
   */
  @Query("SELECT COUNT(DISTINCT p.gameItemId) FROM GameItemPort p")
  long countItemsWithPorts();
}
