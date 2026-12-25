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

package de.greluc.krt.profit.basetool.backend.inventory.internal;

import de.greluc.krt.profit.basetool.backend.inventory.api.InventoryScope;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockCount;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Counts the Lager entries of a place in the database, without loading them (REQ-MAP-021). */
public interface LagerPlaceRepository extends Repository<InventoryItem, UUID> {

  /**
   * Counts the shared entries in scope by place, under the scope of {@link
   * InventoryItemRepository#findGlobalStacks}.
   *
   * @param isAdminAllScope admin all-scopes mode (scope triple, REQ-ORG-003)
   * @param activeOrgUnitId the pinned active org unit, or {@code null}
   * @param memberOrgUnitIds the caller's org-unit memberships
   * @return the places with their number of entries
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.starmap.api.MapStockCount(
        i.location.id, COUNT(i))
      FROM InventoryItem i
      LEFT JOIN i.owningOrgUnit oou
      WHERE i.personal = false AND
      """
          + InventoryScope.TRIPLE
          + " GROUP BY i.location.id")
  List<MapStockCount> countShared(
      @Param("isAdminAllScope") boolean isAdminAllScope,
      @Param("activeOrgUnitId") @Nullable UUID activeOrgUnitId,
      @Param("memberOrgUnitIds") Collection<UUID> memberOrgUnitIds);

  /**
   * Counts a member's own entries by place, the personal and the shared ones.
   *
   * @param userId the member
   * @return the places with their number of entries
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.starmap.api.MapStockCount(
        i.location.id, COUNT(i))
      FROM InventoryItem i
      WHERE i.user.id = :userId
      GROUP BY i.location.id
      """)
  List<MapStockCount> countOwn(@Param("userId") UUID userId);
}
