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

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The RSI identities of the ship types (REQ-P4K-085). */
public interface ShipTypeRsiIdentityRepository extends JpaRepository<ShipTypeRsiIdentity, UUID> {

  /**
   * Lists the identities of one ship type.
   *
   * @param shipTypeId the ship type
   * @return its identities, by RSI id
   */
  List<ShipTypeRsiIdentity> findByShipTypeIdOrderByRsiId(UUID shipTypeId);

  /**
   * Lists the identities whose short store name equals a text, ignoring case.
   *
   * @param storeName the store name
   * @return the identities carrying it
   */
  @Query("SELECT i FROM ShipTypeRsiIdentity i WHERE lower(i.storeName) = lower(:storeName)")
  List<ShipTypeRsiIdentity> findByStoreName(@Param("storeName") String storeName);

  /**
   * Lists the ship types holding an identity of a store slug, ignoring case.
   *
   * @param slug the store slug
   * @return the ids of the ship types, each once
   */
  @Query(
      "SELECT DISTINCT i.shipTypeId FROM ShipTypeRsiIdentity i WHERE lower(i.slug) = lower(:slug)")
  List<UUID> findShipTypeIdsBySlug(@Param("slug") String slug);
}
