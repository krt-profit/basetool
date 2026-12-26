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
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** The reports about shared loadouts. */
public interface LoadoutShareReportRepository extends Repository<LoadoutShareReport, UUID> {

  /**
   * Stores a report unless the reporter has an open one on the loadout.
   *
   * @param id the new report's id
   * @param loadoutId the loadout
   * @param reportedName the loadout's name
   * @param shipTypeName the name of the ship's type
   * @param ownerId the loadout's owner
   * @param reporterId the reporter
   * @param text the reporter's sentence, or {@code null}
   * @param reportedAt the time of the report
   * @return {@code 1} when it was stored, {@code 0} when one is open
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      value =
          """
          INSERT INTO loadout_share_report
              (id, loadout_id, reported_name, ship_type_name, owner_id, reporter_id, report_text,
               reported_at)
          VALUES (:id, :loadoutId, :reportedName, :shipTypeName, :ownerId, :reporterId,
                  CAST(:text AS VARCHAR), :reportedAt)
          ON CONFLICT (loadout_id, reporter_id) WHERE closed_at IS NULL DO NOTHING
          """,
      nativeQuery = true)
  int insertIfNoneOpen(
      @Param("id") UUID id,
      @Param("loadoutId") UUID loadoutId,
      @Param("reportedName") String reportedName,
      @Param("shipTypeName") String shipTypeName,
      @Param("ownerId") UUID ownerId,
      @Param("reporterId") UUID reporterId,
      @Param("text") @Nullable String text,
      @Param("reportedAt") Instant reportedAt);

  /**
   * Locks a loadout against another report and the closing of its reports, so exactly one of two
   * reports is the first.
   *
   * @param loadoutId the loadout
   * @return its id, or nothing when it is gone
   */
  @Query(
      value = "SELECT id FROM ship_loadout WHERE id = :loadoutId FOR NO KEY UPDATE",
      nativeQuery = true)
  Optional<UUID> lockLoadout(@Param("loadoutId") UUID loadoutId);

  /**
   * Reads whom the open reports on a loadout are about, by the state of the database at the call.
   *
   * @param loadoutId the loadout
   * @return the owner, or nothing without an open report
   */
  @Query(
      """
      SELECT DISTINCT r.ownerId FROM LoadoutShareReport r
      WHERE r.loadoutId = :loadoutId AND r.closedAt IS NULL
      """)
  List<UUID> findOwnersOfOpen(@Param("loadoutId") UUID loadoutId);

  /**
   * Tells whether a member has an open report on a loadout.
   *
   * @param loadoutId the loadout
   * @param reporterId the member
   * @return {@code true} when one is open
   */
  boolean existsByLoadoutIdAndReporterIdAndClosedAtIsNull(UUID loadoutId, UUID reporterId);

  /**
   * Tells whether one of some loadouts has an open report.
   *
   * @param loadoutIds the loadouts
   * @return {@code true} when one is open
   */
  boolean existsByLoadoutIdInAndClosedAtIsNull(Collection<UUID> loadoutIds);

  /**
   * Counts the open reports on a loadout.
   *
   * @param loadoutId the loadout
   * @return their number
   */
  long countByLoadoutIdAndClosedAtIsNull(UUID loadoutId);

  /**
   * Finds the earliest open report of each loadout, the longest waiting first.
   *
   * @param page the page to read
   * @return the reports of the page
   */
  @Query(
      """
      SELECT r FROM LoadoutShareReport r
      WHERE r.closedAt IS NULL AND NOT EXISTS (
        SELECT 1 FROM LoadoutShareReport e
        WHERE e.loadoutId = r.loadoutId AND e.closedAt IS NULL
          AND (e.reportedAt < r.reportedAt OR (e.reportedAt = r.reportedAt AND e.id < r.id)))
      ORDER BY r.reportedAt, r.id
      """)
  Page<LoadoutShareReport> findEarliestOpen(Pageable page);

  /**
   * Counts the open reports of some loadouts.
   *
   * @param loadoutIds the loadouts
   * @return the counts; a loadout without an open report is absent
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.loadout.internal.OpenReportCount(
          r.loadoutId, COUNT(r))
      FROM LoadoutShareReport r
      WHERE r.closedAt IS NULL AND r.loadoutId IN :loadoutIds GROUP BY r.loadoutId
      """)
  List<OpenReportCount> countOpenOf(@Param("loadoutIds") Collection<UUID> loadoutIds);

  /**
   * Finds the earliest open report on a loadout.
   *
   * @param loadoutId the loadout
   * @return the report, or nothing without an open one
   */
  Optional<LoadoutShareReport> findFirstByLoadoutIdAndClosedAtIsNullOrderByReportedAtAscIdAsc(
      UUID loadoutId);

  /**
   * Closes the open reports on a loadout.
   *
   * @param loadoutId the loadout
   * @param outcome how they are closed
   * @param closedAt the time
   * @return the reports closed
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      """
      UPDATE LoadoutShareReport r SET r.closedAt = :closedAt, r.outcome = :outcome
      WHERE r.loadoutId = :loadoutId AND r.closedAt IS NULL
      """)
  int closeOpenOf(
      @Param("loadoutId") UUID loadoutId,
      @Param("outcome") LoadoutReportOutcome outcome,
      @Param("closedAt") Instant closedAt);

  /**
   * Deletes the reports closed before a time.
   *
   * @param cutoff the time
   * @return the reports deleted
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("DELETE FROM LoadoutShareReport r WHERE r.closedAt < :cutoff")
  int deleteClosedBefore(@Param("cutoff") Instant cutoff);

  /**
   * Deletes the reports about a member's loadouts and the closed ones the member made. The
   * persistence context stays, so reports it holds are stale.
   *
   * @param userId the member
   * @return the reports deleted
   */
  @Modifying(flushAutomatically = true)
  @Query(
      """
      DELETE FROM LoadoutShareReport r
      WHERE r.ownerId = :userId OR (r.reporterId = :userId AND r.closedAt IS NOT NULL)
      """)
  int deleteAboutAndClosedBy(@Param("userId") UUID userId);

  /**
   * Takes the reporter and the text from the reports a member made. The persistence context stays,
   * so reports it holds are stale.
   *
   * @param userId the member
   * @return the reports changed
   */
  @Modifying(flushAutomatically = true)
  @Query(
      """
      UPDATE LoadoutShareReport r SET r.reporterId = NULL, r.text = NULL
      WHERE r.reporterId = :userId
      """)
  int anonymizeBy(@Param("userId") UUID userId);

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
  @Query("SELECT MIN(r.reportedAt) FROM LoadoutShareReport r WHERE r.closedAt IS NULL")
  Optional<Instant> findOldestOpen();
}
