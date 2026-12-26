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

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The locks {@link ShipRepository} takes on all ships of accounts. */
public interface OwnedShipLocks {

  /**
   * Locks every ship of the given owners in ascending id order without loading one, for an account
   * deletion or merge, which must hold no ship of the member as a managed entity.
   *
   * @param owners the owners' user ids
   * @return the ids of the locked ships, in ascending order
   */
  @Query(
      value = "SELECT id FROM ship WHERE owner_id IN (:owners) ORDER BY id FOR UPDATE",
      nativeQuery = true)
  List<UUID> lockIdsOwnedBy(@Param("owners") Collection<UUID> owners);
}
