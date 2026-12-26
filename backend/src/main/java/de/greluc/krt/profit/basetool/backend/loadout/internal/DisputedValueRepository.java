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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The marks of disputed values. */
public interface DisputedValueRepository extends Repository<DisputedValue, DisputedValue.Key> {

  /**
   * Marks a value, replacing the mark of another Build or formula version.
   *
   * @param shipTypeId the ship type
   * @param value the value's name
   * @param buildVersion the Build
   * @param formulaVersion the version of the formula contract
   * @param markedAt the time
   * @return {@code 0} when the value carries this mark already
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      value =
          """
          INSERT INTO loadout_disputed_value
              (ship_type_id, value_kind, build_version, formula_version, marked_at)
          VALUES (:shipTypeId, :value, :buildVersion, :formulaVersion, :markedAt)
          ON CONFLICT (ship_type_id, value_kind) DO UPDATE
          SET build_version = EXCLUDED.build_version,
              formula_version = EXCLUDED.formula_version,
              marked_at = EXCLUDED.marked_at
          WHERE (loadout_disputed_value.build_version, loadout_disputed_value.formula_version)
              IS DISTINCT FROM (EXCLUDED.build_version, EXCLUDED.formula_version)
          """,
      nativeQuery = true)
  int mark(
      @Param("shipTypeId") UUID shipTypeId,
      @Param("value") String value,
      @Param("buildVersion") String buildVersion,
      @Param("formulaVersion") int formulaVersion,
      @Param("markedAt") Instant markedAt);

  /**
   * Takes the mark from a value.
   *
   * @param reported the value
   * @return {@code 0} when the value carried no mark
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      """
      DELETE FROM DisputedValue d
      WHERE d.key.shipTypeId = :#{#reported.shipTypeId()} AND d.key.value = :#{#reported.value()}
        AND d.buildVersion = :#{#reported.buildVersion()}
        AND d.formulaVersion = :#{#reported.formulaVersion()}
      """)
  int unmark(@Param("reported") ReportedValue reported);

  /**
   * Lists the disputed values of a ship type.
   *
   * @param shipTypeId the ship type
   * @param buildVersion the Build
   * @param formulaVersion the version of the formula contract
   * @return the values
   */
  @Query(
      """
      SELECT d.key.value FROM DisputedValue d
      WHERE d.key.shipTypeId = :shipTypeId AND d.buildVersion = :buildVersion
        AND d.formulaVersion = :formulaVersion
      """)
  Set<LoadoutValueKind> findValues(
      @Param("shipTypeId") UUID shipTypeId,
      @Param("buildVersion") String buildVersion,
      @Param("formulaVersion") int formulaVersion);

  /**
   * Counts the disputed values.
   *
   * @param buildVersion the Build
   * @param formulaVersion the version of the formula contract
   * @return their number over every ship type
   */
  long countByBuildVersionAndFormulaVersion(String buildVersion, int formulaVersion);
}
