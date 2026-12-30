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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction;

import static de.greluc.krt.profit.basetool.backend.catalogue.api.P4kRetirementJpql.LISTED_BLUEPRINT;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Reads live, applied corrections together with their current local catalogue ids. */
@org.springframework.stereotype.Repository
interface CorrectionMarkerRepository extends Repository<P4kCorrection, UUID> {

  /** A marker candidate of the local record aliased {@code r}. */
  String CANDIDATE =
      "SELECT new de.greluc.krt.profit.basetool.backend.catalogue.internal.correction."
          + "CorrectionMarkerRepository$Row(r.id, c) FROM P4kCorrection c JOIN ";

  /** A resting correction may still name an older run than the one that wrote this record. */
  String MATCH =
      " r ON c.recordGuid = r.p4kUuid WHERE c.liftedAt IS NULL AND c.lastAppliedRunId ="
          + " r.p4kSeenRunId AND r.id IN :ids AND r.p4kDeletedAt IS NULL AND r.p4kHiddenAt IS NULL"
          + " AND c.kind = de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind.";

  /**
   * Reads the requested items.
   *
   * @param ids local item ids
   * @return the candidate rows
   */
  @Query(CANDIDATE + "GameItem" + MATCH + "ITEM")
  List<Row> items(@Param("ids") Collection<UUID> ids);

  /**
   * Reads the requested commodities by commodity GUID, independent of shared resource subtypes.
   *
   * @param ids local material ids
   * @return the candidate rows
   */
  @Query(CANDIDATE + "Material" + MATCH + "COMMODITY")
  List<Row> materials(@Param("ids") Collection<UUID> ids);

  /**
   * Reads the requested ship types.
   *
   * @param ids local ship type ids
   * @return the candidate rows
   */
  @Query(CANDIDATE + "ShipType" + MATCH + "SHIP")
  List<Row> ships(@Param("ids") Collection<UUID> ids);

  /**
   * Reads corrected variants by produced-item GUID or exact fallback spelling.
   *
   * @param outputs the requested produced-item GUIDs
   * @param names exact output names of products without a produced-item GUID
   * @return the candidate rows ordered by recipe
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.CorrectionMarkerRepository$Row(
         b.id, c, b.producedItemGuid, b.outputName)
      FROM P4kCorrection c JOIN Blueprint b ON c.recordGuid = b.p4kUuid
      WHERE c.liftedAt IS NULL AND c.lastAppliedRunId = b.p4kSeenRunId
        AND c.kind = de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind.BLUEPRINT
        AND (b.producedItemGuid IN :outputs OR (b.producedItemGuid IS NULL AND b.outputName IN :names))
        AND b.outputName IS NOT NULL AND b.scwikiDeletedAt IS NULL AND\
      """
          + LISTED_BLUEPRINT
          + "ORDER BY b.id")
  List<Row> recipes(@Param("outputs") Set<UUID> outputs, @Param("names") Set<String> names);

  /**
   * A correction with its record identity and, for product matches, the recipe's product identity.
   *
   * @param id the local id
   * @param correction the live candidate
   * @param producedItemGuid the produced item's GUID when present
   * @param outputName the product name for product matches
   */
  record Row(
      @NotNull UUID id,
      @NotNull P4kCorrection correction,
      @Nullable UUID producedItemGuid,
      @Nullable String outputName) {

    /** A correction addressed by local id alone. */
    Row(@NotNull UUID id, @NotNull P4kCorrection correction) {
      this(id, correction, null, null);
    }
  }
}
