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
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data repository for {@link P4kImportRun}. */
public interface P4kImportRunRepository extends JpaRepository<P4kImportRun, UUID> {

  /**
   * Returns the highest change number any applied run carries; within the LIVE Channel that is the
   * change number of the last applied run (REQ-P4K-004).
   *
   * @return the highest change number, empty before the first run
   */
  @Query("SELECT MAX(r.changeNumber) FROM P4kImportRun r")
  Optional<Long> findHighestChangeNumber();

  /**
   * Returns the run with the highest change number, the one applied last among equals, which a
   * finished preview's Build is compared with (REQ-P4K-107).
   *
   * @return the newest applied run, empty before the first run
   */
  Optional<P4kImportRun> findFirstByOrderByChangeNumberDescAppliedAtDesc();

  /**
   * Returns which of some jobs committed an APPLY.
   *
   * @param jobs the job ids
   * @return the ids of the jobs a run names
   */
  @Query("SELECT r.jobId FROM P4kImportRun r WHERE r.jobId IN :jobs")
  Set<UUID> findJobIdsAmong(@Param("jobs") Collection<UUID> jobs);

  /**
   * Returns the run applied last.
   *
   * @return the latest run, empty before the first run
   */
  Optional<P4kImportRun> findFirstByOrderByAppliedAtDesc();

  /**
   * Reads the current build without loading the import's completeness records.
   *
   * @return the last applied build version, or empty before the first run
   */
  @Query("SELECT r.buildVersion FROM P4kImportRun r ORDER BY r.appliedAt DESC LIMIT 1")
  Optional<String> findLatestBuildVersion();

  /**
   * Returns the newest run with one of some sweep outcomes for a kind, and every run after it.
   *
   * @param kind the kind
   * @param outcomes the outcomes
   * @return the ids of the runs, empty when no run has such an outcome
   */
  @Query(
      "SELECT r.id FROM P4kImportRun r WHERE r.appliedAt >= (SELECT MAX(n.appliedAt)"
          + " FROM P4kImportRun n JOIN n.kinds k WHERE k.kind = :kind AND k.sweep IN :outcomes)")
  Set<UUID> findIdsSinceNewest(
      @Param("kind") P4kKind kind, @Param("outcomes") Collection<P4kSweepOutcome> outcomes);

  /**
   * Returns the run applied last among those whose patch version is known, the comparison basis of
   * "P4K import due" (REQ-OBS-022).
   *
   * @return the latest run with a patch version, empty when no run has one
   */
  Optional<P4kImportRun> findFirstByPatchVersionIsNotNullOrderByAppliedAtDesc();

  /**
   * Returns the last two applied runs, newest first, for the last-run gauges and the {@code
   * itemClass} null share's change (REQ-OBS-022).
   *
   * @return at most two runs, newest first
   */
  List<P4kImportRun> findTop2ByOrderByAppliedAtDesc();

  /**
   * Pages the applied runs, newest first (REQ-P4K-015).
   *
   * @param pageable the page
   * @return the page of runs
   */
  Page<P4kImportRun> findAllByOrderByAppliedAtDesc(Pageable pageable);

  /**
   * Returns the ids of the admins who applied an import before {@code cutoff}, the candidates of
   * the name retention (REQ-DATA-047).
   *
   * @param cutoff the oldest import whose admin id is kept
   * @param sentinel {@code HandleAnonymisation#SENTINEL_ID}
   * @return the distinct admin ids
   */
  @Query(
      "SELECT DISTINCT r.createdBy FROM P4kImportRun r"
          + " WHERE r.appliedAt < :cutoff AND r.createdBy <> :sentinel")
  Set<UUID> findCreatorsAppliedBefore(
      @Param("cutoff") Instant cutoff, @Param("sentinel") UUID sentinel);

  /**
   * Replaces the admin id of the imports applied before {@code cutoff} by one of {@code actors}
   * with {@code sentinel} (REQ-DATA-047).
   *
   * @param actors the ids of deleted accounts
   * @param cutoff the oldest import whose admin id is kept
   * @param sentinel {@code HandleAnonymisation#SENTINEL_ID}
   * @return the number of imports changed
   */
  @Modifying
  @Query(
      "UPDATE P4kImportRun r SET r.createdBy = :sentinel"
          + " WHERE r.appliedAt < :cutoff AND r.createdBy IN :actors")
  int replaceCreatorsAppliedBefore(
      @Param("actors") Collection<UUID> actors,
      @Param("cutoff") Instant cutoff,
      @Param("sentinel") UUID sentinel);
}
