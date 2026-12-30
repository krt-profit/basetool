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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data repository for {@link P4kCorrection}. */
public interface P4kCorrectionRepository extends JpaRepository<P4kCorrection, UUID> {

  /**
   * Reads every live correction, the input of an import's overlay (REQ-P4K-092).
   *
   * @return the live corrections, oldest first
   */
  List<P4kCorrection> findByLiftedAtIsNullOrderByCreatedAtAscIdAsc();

  /**
   * Reads marker candidates, matching the latest record run for the kinds shared with scmdb.
   *
   * @param kind the kind
   * @return the corrections, in no particular order
   */
  @Query(
      """
      SELECT c FROM P4kCorrection c
      WHERE c.kind = :kind AND c.liftedAt IS NULL AND c.lastAppliedRunId IS NOT NULL
        AND (c.placementPath IS NOT NULL OR c.fieldPath NOT LIKE '%[%')
        AND (c.kind <> de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind.ITEM
             OR EXISTS (SELECT i.id FROM GameItem i
                        WHERE i.p4kUuid = c.recordGuid AND i.p4kSeenRunId = c.lastAppliedRunId))
        AND (c.kind <> de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind.BLUEPRINT
             OR EXISTS (SELECT b.id FROM Blueprint b
                        WHERE b.p4kUuid = c.recordGuid AND b.p4kSeenRunId = c.lastAppliedRunId))
      """)
  List<P4kCorrection> findExchangeCandidates(@Param("kind") P4kKind kind);

  /**
   * Returns when any correction was last written: created, changed or lifted, each of which stamps
   * the row's update time (REQ-CATX-004).
   *
   * @return the latest update time, empty without any correction
   */
  @Query("SELECT MAX(c.updatedAt) FROM P4kCorrection c")
  Optional<Instant> findLastChangeAt();

  /**
   * Pages the live corrections that match every given filter, newest first (REQ-P4K-093).
   *
   * @param source the source, or {@code null} for both
   * @param kind the kind, or {@code null} for every kind
   * @param recordGuid the record GUID, or {@code null} for every record
   * @param fieldPath the path text, or {@code null} for every path
   * @param pageable the page
   * @return the page
   */
  @Query(
      """
      SELECT c FROM P4kCorrection c
      WHERE c.liftedAt IS NULL
        AND (:source IS NULL OR c.source = :source)
        AND (:kind IS NULL OR c.kind = :kind)
        AND (:recordGuid IS NULL OR c.recordGuid = :recordGuid)
        AND (:fieldPath IS NULL OR c.fieldPath = :fieldPath)
      ORDER BY c.createdAt DESC, c.id DESC
      """)
  Page<P4kCorrection> findLiveMatching(
      @Param("source") @Nullable P4kCorrectionSource source,
      @Param("kind") @Nullable P4kKind kind,
      @Param("recordGuid") @Nullable UUID recordGuid,
      @Param("fieldPath") @Nullable String fieldPath,
      Pageable pageable);

  /**
   * Pages the lifted corrections that match every given filter, last lifted first (REQ-P4K-093).
   *
   * @param source the source, or {@code null} for both
   * @param kind the kind, or {@code null} for every kind
   * @param recordGuid the record GUID, or {@code null} for every record
   * @param fieldPath the path text, or {@code null} for every path
   * @param pageable the page
   * @return the page
   */
  @Query(
      """
      SELECT c FROM P4kCorrection c
      WHERE c.liftedAt IS NOT NULL
        AND (:source IS NULL OR c.source = :source)
        AND (:kind IS NULL OR c.kind = :kind)
        AND (:recordGuid IS NULL OR c.recordGuid = :recordGuid)
        AND (:fieldPath IS NULL OR c.fieldPath = :fieldPath)
      ORDER BY c.liftedAt DESC, c.id DESC
      """)
  Page<P4kCorrection> findLiftedMatching(
      @Param("source") @Nullable P4kCorrectionSource source,
      @Param("kind") @Nullable P4kKind kind,
      @Param("recordGuid") @Nullable UUID recordGuid,
      @Param("fieldPath") @Nullable String fieldPath,
      Pageable pageable);

  /**
   * Finds the live correction of one address and source.
   *
   * @param kind the kind
   * @param recordGuid the record GUID
   * @param fieldPath the path text
   * @param listIndex the list index, or {@code null}
   * @param source the source
   * @return the live correction, if one exists
   */
  @Query(
      """
      SELECT c FROM P4kCorrection c
      WHERE c.kind = :kind AND c.recordGuid = :recordGuid AND c.fieldPath = :fieldPath
        AND ((:listIndex IS NULL AND c.listIndex IS NULL) OR c.listIndex = :listIndex)
        AND c.source = :source AND c.liftedAt IS NULL
      """)
  Optional<P4kCorrection> findLive(
      @Param("kind") P4kKind kind,
      @Param("recordGuid") UUID recordGuid,
      @Param("fieldPath") String fieldPath,
      @Param("listIndex") @Nullable Integer listIndex,
      @Param("source") P4kCorrectionSource source);

  /**
   * Reads the live corrections of one source (REQ-P4K-091).
   *
   * @param source the source
   * @return the live corrections of that source
   */
  List<P4kCorrection> findBySourceAndLiftedAtIsNull(P4kCorrectionSource source);

  /**
   * Reads the live corrections of one source, oldest first (REQ-P4K-099).
   *
   * @param source the source
   * @return the live corrections of that source
   */
  List<P4kCorrection> findBySourceAndLiftedAtIsNullOrderByCreatedAtAscIdAsc(
      P4kCorrectionSource source);

  /**
   * Counts the live corrections of one source (REQ-OBS-022).
   *
   * @param source the source
   * @return the number of live corrections
   */
  long countBySourceAndLiftedAtIsNull(P4kCorrectionSource source);

  /**
   * Returns the ids of the curators who made a correction before {@code cutoff}, the candidates of
   * the name retention (REQ-DATA-047).
   *
   * @param cutoff the oldest act whose curator id is kept
   * @param sentinel {@code HandleAnonymisation#SENTINEL_ID}
   * @return the distinct curator ids
   */
  @Query(
      """
      SELECT DISTINCT c.createdBy FROM P4kCorrection c
      WHERE c.createdAt < :cutoff AND c.createdBy IS NOT NULL AND c.createdBy <> :sentinel
      """)
  Set<UUID> findCreatorsBefore(@Param("cutoff") Instant cutoff, @Param("sentinel") UUID sentinel);

  /**
   * Returns the ids of the curators who lifted a correction before {@code cutoff} (REQ-DATA-047).
   *
   * @param cutoff the oldest act whose curator id is kept
   * @param sentinel {@code HandleAnonymisation#SENTINEL_ID}
   * @return the distinct curator ids
   */
  @Query(
      """
      SELECT DISTINCT c.liftedBy FROM P4kCorrection c
      WHERE c.liftedAt < :cutoff AND c.liftedBy IS NOT NULL AND c.liftedBy <> :sentinel
      """)
  Set<UUID> findLiftersBefore(@Param("cutoff") Instant cutoff, @Param("sentinel") UUID sentinel);

  /**
   * Replaces the curator ids of {@code actors} on the corrections made or lifted before {@code
   * cutoff} with {@code sentinel} (REQ-DATA-047).
   *
   * @param actors the ids of deleted accounts
   * @param cutoff the oldest act whose curator id is kept
   * @param sentinel {@code HandleAnonymisation#SENTINEL_ID}
   * @return the number of corrections changed
   */
  @Modifying
  @Query(
      """
      UPDATE P4kCorrection c SET
        c.createdBy = CASE WHEN c.createdAt < :cutoff AND c.createdBy IN :actors
                          THEN :sentinel ELSE c.createdBy END,
        c.liftedBy = CASE WHEN c.liftedAt < :cutoff AND c.liftedBy IN :actors
                          THEN :sentinel ELSE c.liftedBy END
      WHERE (c.createdAt < :cutoff AND c.createdBy IN :actors)
         OR (c.liftedAt < :cutoff AND c.liftedBy IN :actors)
      """)
  int replaceActorsBefore(
      @Param("actors") Collection<UUID> actors,
      @Param("cutoff") Instant cutoff,
      @Param("sentinel") UUID sentinel);

  /**
   * Returns the ids of the curators who replaced a correction's reason before {@code cutoff}
   * (REQ-DATA-047).
   *
   * @param cutoff the oldest act whose curator id is kept
   * @param sentinel {@code HandleAnonymisation#SENTINEL_ID}
   * @return the distinct curator ids
   */
  @Query(
      value =
          """
          SELECT DISTINCT h.replaced_by FROM p4k_correction_reason_history h
          WHERE h.replaced_at < :cutoff AND h.replaced_by <> :sentinel
          """,
      nativeQuery = true)
  Set<UUID> findReasonReplacersBefore(
      @Param("cutoff") Instant cutoff, @Param("sentinel") UUID sentinel);

  /**
   * Replaces the curator ids of {@code actors} on the reason versions replaced before {@code
   * cutoff} with {@code sentinel} (REQ-DATA-047).
   *
   * @param actors the ids of deleted accounts
   * @param cutoff the oldest act whose curator id is kept
   * @param sentinel {@code HandleAnonymisation#SENTINEL_ID}
   * @return the number of reason versions changed
   */
  @Modifying(clearAutomatically = true)
  @Query(
      value =
          """
          UPDATE p4k_correction_reason_history SET replaced_by = :sentinel
          WHERE replaced_at < :cutoff AND replaced_by IN (:actors)
          """,
      nativeQuery = true)
  int replaceReasonReplacersBefore(
      @Param("actors") Collection<UUID> actors,
      @Param("cutoff") Instant cutoff,
      @Param("sentinel") UUID sentinel);
}
