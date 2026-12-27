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

package de.greluc.krt.profit.basetool.backend.hangar.api;

import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Which hangar ships are whose, without reading the ships. */
public interface ShipOwnershipRepository extends Repository<Ship, UUID> {

  /**
   * Lists the ships of an owner by id.
   *
   * @param ownerId the owner
   * @return the ids of all their ships, hidden loaners included
   */
  @Query("SELECT s.id FROM Ship s WHERE s.owner.id = :ownerId")
  Set<UUID> findIdsByOwnerId(@Param("ownerId") UUID ownerId);
}
