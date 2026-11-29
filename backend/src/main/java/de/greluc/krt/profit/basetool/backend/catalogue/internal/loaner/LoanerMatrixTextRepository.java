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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Persists the distinct texts of the loaner matrix and their mappings (REQ-HANGAR-027). */
public interface LoanerMatrixTextRepository extends JpaRepository<LoanerMatrixText, UUID> {

  /**
   * Reads every text with its mapped ship types.
   *
   * @return the texts in no particular order
   */
  @EntityGraph(attributePaths = "shipTypeIds")
  @Query("SELECT t FROM LoanerMatrixText t")
  List<LoanerMatrixText> findAllWithShipTypes();

  /**
   * Reads the texts of one kind among the given ones, with their mapped ship types.
   *
   * @param kind the cell the texts come from
   * @param texts the texts asked about
   * @return the texts already known
   */
  @EntityGraph(attributePaths = "shipTypeIds")
  List<LoanerMatrixText> findByKindAndTextIn(LoanerTextKind kind, Collection<String> texts);

  /**
   * Reads the texts of one kind and resolution with their mapped ship types.
   *
   * @param kind the cell the texts come from
   * @param resolution what an administrator decided
   * @return the texts
   */
  @EntityGraph(attributePaths = "shipTypeIds")
  List<LoanerMatrixText> findByKindAndResolution(
      LoanerTextKind kind, LoanerTextResolution resolution);

  /**
   * Reads the texts with the given ids and their mapped ship types.
   *
   * @param ids the texts
   * @return the texts found
   */
  @EntityGraph(attributePaths = "shipTypeIds")
  List<LoanerMatrixText> findByIdIn(Collection<UUID> ids);

  /**
   * Reads the texts that map to a ship type.
   *
   * @param shipTypeId the ship type
   * @return the texts mapping to it, with their mapped ship types
   */
  @EntityGraph(attributePaths = "shipTypeIds")
  @Query(
      "SELECT DISTINCT t FROM LoanerMatrixText t WHERE :shipTypeId MEMBER OF t.shipTypeIds"
          + " ORDER BY t.id")
  List<LoanerMatrixText> findMappingTo(@Param("shipTypeId") UUID shipTypeId);

  /**
   * Tells which of the given ship types a text maps to.
   *
   * @param shipTypeIds the ship types asked about
   * @return the mapped ones among them
   */
  @Query(
      value =
          "SELECT DISTINCT ship_type_id FROM loaner_matrix_text_ship_type"
              + " WHERE ship_type_id IN (:ids)",
      nativeQuery = true)
  Set<UUID> findMappedShipTypes(@Param("ids") Collection<UUID> shipTypeIds);
}
