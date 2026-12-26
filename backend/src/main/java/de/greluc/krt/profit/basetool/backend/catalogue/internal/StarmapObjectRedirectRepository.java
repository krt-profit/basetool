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
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Stores the aliases of the starmap objects that carry a storage place (REQ-CATX-008). */
public interface StarmapObjectRedirectRepository
    extends JpaRepository<StarmapObjectRedirect, UUID> {

  /**
   * Returns every alias with the starmap object it resolves to.
   *
   * @return the pairs ordered by the former id
   */
  @NotNull
  @Query(
      "SELECT new de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectPair("
          + "r.id, r.canonicalObject.id) FROM StarmapObjectRedirect r ORDER BY r.id")
  List<CatalogueRedirectPair> findPairs();

  /**
   * Finds the starmap object a former id resolves to.
   *
   * @param formerId the former id
   * @return the object's id, or empty without an alias
   */
  @NotNull
  @Query("SELECT r.canonicalObject.id FROM StarmapObjectRedirect r WHERE r.id = :formerId")
  Optional<UUID> findTarget(@Param("formerId") UUID formerId);

  /**
   * Keeps a former id as an alias of a starmap object.
   *
   * @param formerId the id no object has any more
   * @param objectId the object that carries the place
   * @return the number of aliases written
   */
  @Modifying
  @Query(
      value =
          "INSERT INTO starmap_object_redirect (id, canonical_id) VALUES (:formerId, :objectId)",
      nativeQuery = true)
  int alias(@Param("formerId") UUID formerId, @Param("objectId") UUID objectId);
}
