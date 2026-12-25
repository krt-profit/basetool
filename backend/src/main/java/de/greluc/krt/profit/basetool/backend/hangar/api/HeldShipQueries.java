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

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The queries for one entry of a member's hangar, own ship or loaner. */
public interface HeldShipQueries {

  /**
   * Finds an entry of a member's hangar, own ship or loaner; another member's is not returned.
   *
   * @param id the ship's id
   * @param owner the member
   * @return the ship, if it exists and the member holds it
   */
  @Query("SELECT s FROM Ship s WHERE s.id = :id AND s.owner.id = :owner")
  Optional<Ship> findHeldBy(@Param("id") UUID id, @Param("owner") UUID owner);

  /**
   * Locks an entry of a member's hangar, own ship or loaner, so that writes of what belongs to the
   * ship queue; another member's is neither returned nor locked.
   *
   * @param id the ship's id
   * @param owner the member
   * @return the ship, locked for this transaction, if it exists and the member holds it
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT s FROM Ship s WHERE s.id = :id AND s.owner.id = :owner")
  Optional<Ship> lockHeldBy(@Param("id") UUID id, @Param("owner") UUID owner);
}
