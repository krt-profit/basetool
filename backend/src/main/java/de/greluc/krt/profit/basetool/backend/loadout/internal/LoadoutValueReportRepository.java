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
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The reports about values of the calculator, with the lock that orders those of one ship type. */
public interface LoadoutValueReportRepository extends JpaRepository<LoadoutValueReport, UUID> {

  /** The advisory-lock space of the reports of a ship type, {@code LVRP} in ASCII. */
  int SHIP_TYPE_LOCK_SPACE = 0x4C565250;

  /**
   * Takes the lock of a ship type's reports for the transaction, so the third of three reports sees
   * the other two.
   *
   * @param key the ship type's lock key; two types may have the same one, which only makes them
   *     wait
   * @return always {@code 1}
   */
  @Query(
      value = "SELECT 1 FROM pg_advisory_xact_lock(" + SHIP_TYPE_LOCK_SPACE + ", :key)",
      nativeQuery = true)
  int lockShipType(@Param("key") int key);

  /**
   * Lists the reports of a value that were not rejected.
   *
   * @param reported the value
   * @return the open and the confirmed ones
   */
  @Query(
      """
      SELECT r FROM LoadoutValueReport r
      WHERE r.shipTypeId = :#{#reported.shipTypeId()} AND r.value = :#{#reported.value()}
        AND r.buildVersion = :#{#reported.buildVersion()}
        AND r.formulaVersion = :#{#reported.formulaVersion()}
        AND (r.outcome IS NULL OR r.outcome = LoadoutReportOutcome.CONFIRMED)
      """)
  List<LoadoutValueReport> findNotRejected(@Param("reported") ReportedValue reported);

  /**
   * Lists the values with open reports, the longest waiting first.
   *
   * @param page the page to read
   * @return the values of the page
   */
  @Query(
      value =
          """
          SELECT new de.greluc.krt.profit.basetool.backend.loadout.internal.ReportedValueDto(
              new de.greluc.krt.profit.basetool.backend.loadout.internal.ReportedValue(
                  r.shipTypeId, r.value, r.buildVersion, r.formulaVersion),
              MAX(r.shipTypeName), COUNT(r), MIN(r.reportedAt))
          FROM LoadoutValueReport r WHERE r.closedAt IS NULL
          GROUP BY r.shipTypeId, r.value, r.buildVersion, r.formulaVersion
          ORDER BY MIN(r.reportedAt), r.shipTypeId, r.value, r.buildVersion, r.formulaVersion
          """,
      countQuery =
          """
          SELECT COUNT(*) FROM (
            SELECT r.shipTypeId AS shipType FROM LoadoutValueReport r WHERE r.closedAt IS NULL
            GROUP BY r.shipTypeId, r.value, r.buildVersion, r.formulaVersion) open
          """)
  Page<ReportedValueDto> findOpenValues(Pageable page);

  /**
   * Lists the open reports of a value, the oldest first.
   *
   * @param reported the value
   * @param page the page to read
   * @return the reports of the page
   */
  @Query(
      """
      SELECT r FROM LoadoutValueReport r
      WHERE r.shipTypeId = :#{#reported.shipTypeId()} AND r.value = :#{#reported.value()}
        AND r.buildVersion = :#{#reported.buildVersion()}
        AND r.formulaVersion = :#{#reported.formulaVersion()}
        AND r.closedAt IS NULL
      ORDER BY r.reportedAt, r.id
      """)
  Page<LoadoutValueReport> findOpenOf(@Param("reported") ReportedValue reported, Pageable page);

  /**
   * Closes the open reports of a value.
   *
   * @param reported the value
   * @param outcome how they are closed
   * @param closedAt the time
   * @return the reports closed
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      """
      UPDATE LoadoutValueReport r SET r.closedAt = :closedAt, r.outcome = :outcome
      WHERE r.shipTypeId = :#{#reported.shipTypeId()} AND r.value = :#{#reported.value()}
        AND r.buildVersion = :#{#reported.buildVersion()}
        AND r.formulaVersion = :#{#reported.formulaVersion()}
        AND r.closedAt IS NULL
      """)
  int closeOpenOf(
      @Param("reported") ReportedValue reported,
      @Param("outcome") LoadoutReportOutcome outcome,
      @Param("closedAt") Instant closedAt);

  /**
   * Deletes the reports closed before a time.
   *
   * @param cutoff the time
   * @return the reports deleted
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("DELETE FROM LoadoutValueReport r WHERE r.closedAt < :cutoff")
  int deleteClosedBefore(@Param("cutoff") Instant cutoff);

  /**
   * Deletes the reports a member made. The persistence context stays, so reports it holds are
   * stale.
   *
   * @param reporterId the member
   * @return the reports deleted
   */
  @Modifying(flushAutomatically = true)
  @Query("DELETE FROM LoadoutValueReport r WHERE r.reporterId = :reporterId")
  int deleteBy(@Param("reporterId") UUID reporterId);

  /**
   * Counts the open reports.
   *
   * @return their number
   */
  long countByClosedAtIsNull();

  /**
   * Counts the closed reports that are still kept.
   *
   * @return their number
   */
  long countByClosedAtIsNotNull();

  /**
   * Finds when the oldest open report was made.
   *
   * @return the time, or nothing without an open report
   */
  @Query("SELECT MIN(r.reportedAt) FROM LoadoutValueReport r WHERE r.closedAt IS NULL")
  Optional<Instant> findOldestOpen();
}
