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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data repository for {@link P4kImportChange}. */
public interface P4kImportChangeRepository extends JpaRepository<P4kImportChange, UUID> {

  /**
   * Counts a run's report rows of one kind, change type and field (REQ-OBS-022).
   *
   * @param runId the run
   * @param kind the kind
   * @param changeType the change type
   * @param fieldName the field name
   * @return the number of rows
   */
  long countByRunIdAndKindAndChangeTypeAndFieldName(
      UUID runId, P4kKind kind, P4kChangeType changeType, String fieldName);

  /**
   * Counts the distinct values one field of a run's report rows of one change type names, over all
   * kinds (REQ-OBS-030).
   *
   * @param runId the run
   * @param changeType the change type
   * @param fieldName the field name
   * @return the number of distinct {@code new_value}s
   */
  @Query(
      """
      SELECT COUNT(DISTINCT c.newValue) FROM P4kImportChange c
      WHERE c.runId = :runId AND c.changeType = :changeType AND c.fieldName = :fieldName
      """)
  long countDistinctNewValues(
      @Param("runId") UUID runId,
      @Param("changeType") P4kChangeType changeType,
      @Param("fieldName") String fieldName);

  /**
   * Lists the report rows of one change type among some runs and GUIDs, for the review list's
   * record names.
   *
   * @param changeType the change type
   * @param runIds the runs
   * @param guids the GUIDs
   * @return the matching rows, in no particular order
   */
  List<P4kImportChange> findByChangeTypeAndRunIdInAndGuidIn(
      P4kChangeType changeType, Collection<UUID> runIds, Collection<UUID> guids);

  /**
   * Lists the skipped sweeps for one of some reasons after which no run swept the same kind or
   * table: every later run either skipped it for another reason or is an earlier hold of the row
   * listed.
   *
   * @param skipped the change type of a skipped sweep
   * @param reasons the {@code field_name}s that count
   * @return at most one row per kind and table, the newest
   */
  @Query(
      """
      SELECT c FROM P4kImportChange c JOIN P4kImportRun r ON r.id = c.runId
      WHERE c.changeType = :skipped AND c.fieldName IN :reasons
      AND NOT EXISTS (
        SELECT l.id FROM P4kImportRun l
        WHERE l.appliedAt > r.appliedAt
        AND NOT EXISTS (
          SELECT s.id FROM P4kImportChange s
          WHERE s.runId = l.id AND s.kind = c.kind AND s.changeType = :skipped
          AND s.className IS NOT DISTINCT FROM c.className AND s.fieldName NOT IN :reasons))
      """)
  List<P4kImportChange> findStandingHolds(
      @Param("skipped") P4kChangeType skipped, @Param("reasons") Collection<String> reasons);

  /**
   * Deletes the rows of one change type and some kinds that every run but one wrote (REQ-P4K-014);
   * flushes the persistence context first, so the kept run's pending rows are written before.
   *
   * @param changeType the change type
   * @param kinds the kinds, not empty
   * @param keptRunId the run whose rows stay
   * @return the number of rows deleted
   */
  @Modifying(flushAutomatically = true)
  @Query(
      """
      DELETE FROM P4kImportChange c
      WHERE c.changeType = :changeType AND c.kind IN :kinds AND c.runId <> :keptRunId
      """)
  int deleteOtherRuns(
      @Param("changeType") P4kChangeType changeType,
      @Param("kinds") Collection<P4kKind> kinds,
      @Param("keptRunId") UUID keptRunId);

  /**
   * Pages the report rows of one run in the order the run found them, optionally filtered by kind
   * and change type (REQ-P4K-015).
   *
   * @param runId the run
   * @param kind the kind to show, or {@code null} for all
   * @param changeType the change type to show, or {@code null} for all
   * @param pageable the page, its sort ignored
   * @return the page of rows
   */
  @Query(
      """
      SELECT c FROM P4kImportChange c WHERE c.runId = :runId
      AND (:kind IS NULL OR c.kind = :kind)
      AND (:changeType IS NULL OR c.changeType = :changeType)
      ORDER BY c.position ASC
      """)
  Page<P4kImportChange> findPage(
      @Param("runId") UUID runId,
      @Param("kind") @Nullable P4kKind kind,
      @Param("changeType") @Nullable P4kChangeType changeType,
      Pageable pageable);
}
