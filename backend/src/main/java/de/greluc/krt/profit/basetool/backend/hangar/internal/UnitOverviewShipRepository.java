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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipScope;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The reads of the unit overview's single ship and of the units it shows a member's ships to. */
interface UnitOverviewShipRepository extends Repository<Ship, UUID> {

  /**
   * Lists the org units a member's ships belong to.
   *
   * @param ownerId the member
   * @return the distinct org unit ids; a ship without a unit adds none
   */
  @Query("SELECT DISTINCT o.id FROM Ship s JOIN s.owningOrgUnit o WHERE s.owner.id = :ownerId")
  List<UUID> findOrgUnitIdsOwnedBy(@Param("ownerId") UUID ownerId);

  /**
   * Finds a ship or shown loaner within the caller's scope by the same predicate as {@link
   * ShipRepository#findByShipTypeInScoped}.
   *
   * @param shipId the ship
   * @param isAdminAllScope {@code true} iff the caller is an admin without an active selection
   * @param activeOrgUnitId the pinned OrgUnit id, or {@code null} when no pin is active
   * @param memberOrgUnitIds the union of OrgUnits the caller belongs to
   * @return the ship, or nothing when it is unknown, hidden or out of scope
   */
  @EntityGraph(attributePaths = {"shipType", "owningOrgUnit"})
  @Query(
      "SELECT s FROM Ship s WHERE s.id = :shipId AND "
          + ShipScope.TRIPLE
          + " AND"
          + ShipRepository.NOT_HIDDEN_LOANER)
  Optional<Ship> findScoped(
      @Param("shipId") UUID shipId,
      @Param("isAdminAllScope") boolean isAdminAllScope,
      @Param("activeOrgUnitId") @Nullable UUID activeOrgUnitId,
      @Param("memberOrgUnitIds") Collection<UUID> memberOrgUnitIds);
}
