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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectPair;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Persists the aliases a manufacturer merge leaves behind (REQ-CATX-008). */
public interface ManufacturerRedirectRepository extends JpaRepository<ManufacturerRedirect, UUID> {

  /**
   * Records the retired manufacturer's id as an alias of the survivor.
   *
   * @param retiredId the merged manufacturer's id
   * @param survivorId the manufacturer that stays
   * @return the number of inserted rows, 1
   */
  @Modifying(flushAutomatically = true)
  @Query(
      value =
          """
          INSERT INTO manufacturer_redirect (id, canonical_id)
          VALUES (:retiredId, :survivorId)
          """,
      nativeQuery = true)
  int alias(@Param("retiredId") UUID retiredId, @Param("survivorId") UUID survivorId);

  /**
   * Returns every alias with the manufacturer it resolves to.
   *
   * @return the pairs ordered by the retired id
   */
  @NotNull
  @Query(
      "SELECT new de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectPair("
          + "r.id, r.canonicalManufacturer.id) FROM ManufacturerRedirect r ORDER BY r.id")
  List<CatalogueRedirectPair> findPairs();
}
