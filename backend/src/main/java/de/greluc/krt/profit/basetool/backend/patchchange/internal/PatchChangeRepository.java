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

package de.greluc.krt.profit.basetool.backend.patchchange.internal;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** Spring Data repository of the patch changes (REQ-PATCH-001). */
@Repository
public interface PatchChangeRepository extends JpaRepository<PatchChange, UUID> {

  /** The advisory-lock space of the patch-change history, {@code PTCH} in ASCII. */
  int HISTORY_LOCK_SPACE = 0x50544348;

  /**
   * Takes the transaction-scoped lock that serialises every write of the history, so two triggers
   * or a trigger and a label correction never judge the order of labels and live times on a stale
   * read.
   *
   * @return always {@code 1}
   */
  @Query(
      value = "SELECT 1 FROM pg_advisory_xact_lock(" + HISTORY_LOCK_SPACE + ", 0)",
      nativeQuery = true)
  int lockHistory();

  /**
   * Bounds every lock wait for the rest of the transaction ({@code set_config} with {@code
   * is_local}); a wait past the bound fails its statement with SQLSTATE {@code 55P03}, which
   * arrives as a {@code PessimisticLockingFailureException}.
   *
   * @param timeout the bound as a {@code lock_timeout} setting, such as {@code 20000ms}
   * @return the setting as PostgreSQL stored it
   */
  @Query(value = "SELECT set_config('lock_timeout', :timeout, true)", nativeQuery = true)
  String boundLockWaits(@Param("timeout") String timeout);

  /**
   * Takes the history's lock in shared mode, so relocations run side by side but never beside a
   * trigger or a phase end, which take it exclusively (REQ-PATCH-026).
   *
   * @return always {@code 1}
   */
  @Query(
      value = "SELECT 1 FROM pg_advisory_xact_lock_shared(" + HISTORY_LOCK_SPACE + ", 0)",
      nativeQuery = true)
  int lockHistoryShared();

  /**
   * Tries the history's lock in shared mode without waiting, for a write the relocation lock judges
   * (REQ-PATCH-064): it fails while a trigger, a phase end or a label correction holds the lock or
   * waits for it, so such a write never waits behind them while it holds other locks.
   *
   * @return {@code true} when the transaction holds the lock now
   */
  @Query(
      value = "SELECT pg_try_advisory_xact_lock_shared(" + HISTORY_LOCK_SPACE + ", 0)",
      nativeQuery = true)
  boolean tryLockHistoryShared();

  /**
   * Returns the latest patch change that asked for a new home location, the only one whose phase
   * can be open (REQ-PATCH-024).
   *
   * @return the latest one with the prompt on, or empty when none asked
   */
  Optional<PatchChange> findFirstByHomeLocationPromptTrueOrderByLiveAtDesc();

  /**
   * Ends a home-location phase, leaving the label and its version untouched.
   *
   * @param id the patch change
   * @param endedAt when the phase ended
   * @param endedBy the admin who ended it, or {@code null} when no member is known
   * @return {@code 1} when the phase ended now, {@code 0} when it had ended before
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      value =
          "UPDATE patch_change SET phase_ended_at = :endedAt, phase_ended_by = :endedBy"
              + " WHERE id = :id AND home_location_prompt AND phase_ended_at IS NULL",
      nativeQuery = true)
  int endPhase(
      @Param("id") UUID id,
      @Param("endedAt") Instant endedAt,
      @Param("endedBy") @Nullable UUID endedBy);

  /**
   * Returns the latest patch change by live time.
   *
   * @return the latest one, or empty before the first
   */
  Optional<PatchChange> findFirstByOrderByLiveAtDesc();

  /**
   * Returns the patch change live before a given one.
   *
   * @param liveAt the given one's live time
   * @return the latest patch change live before it, or empty for the first
   */
  Optional<PatchChange> findFirstByLiveAtLessThanOrderByLiveAtDesc(Instant liveAt);

  /**
   * Returns the patch change live after a given one.
   *
   * @param liveAt the given one's live time
   * @return the earliest patch change live after it, or empty for the latest
   */
  Optional<PatchChange> findFirstByLiveAtGreaterThanOrderByLiveAtAsc(Instant liveAt);

  /**
   * Tells whether another patch change carries a label.
   *
   * @param label the label
   * @param id the patch change to leave out
   * @return {@code true} when a different patch change has that label
   */
  boolean existsByLabelAndIdNot(String label, UUID id);

  /**
   * Lists every patch change with its wipe groups, counts and exceptions, newest live time first,
   * for the admin history (REQ-PATCH-008), in two statements however long the history is. Runs
   * inside the caller's transaction, whose persistence context the second statement fills.
   *
   * @return the history
   */
  default @NotNull List<PatchChange> findHistory() {
    List<PatchChange> records = findAllByOrderByLiveAtDesc();
    if (!records.isEmpty()) {
      findWithWipeExceptionsByIdIn(records.stream().map(PatchChange::getId).toList());
    }
    return records;
  }

  /**
   * Lists every patch change with its wipe groups and counts, newest live time first.
   *
   * @return the patch changes
   */
  @EntityGraph(attributePaths = {"wipeGroups", "effectCounts"})
  List<PatchChange> findAllByOrderByLiveAtDesc();

  /**
   * Loads the given patch changes with their wipe exceptions in one statement, apart from the wipe
   * groups and counts so their rows do not multiply.
   *
   * @param ids the patch changes
   * @return the patch changes found
   */
  @EntityGraph(attributePaths = "wipeExceptions")
  List<PatchChange> findWithWipeExceptionsByIdIn(Collection<UUID> ids);

  /**
   * Loads one patch change with its wipe groups and counts.
   *
   * @param id the patch change
   * @return the patch change, or empty when none has that id
   */
  @EntityGraph(attributePaths = {"wipeGroups", "effectCounts"})
  Optional<PatchChange> findWithDetailsById(UUID id);

  /**
   * Reads the labels of the given patch changes.
   *
   * @param ids the patch changes
   * @return one id and label pair per patch change found
   */
  @Query("SELECT p.id AS id, p.label AS label FROM PatchChange p WHERE p.id IN :ids")
  List<LabelRow> findLabels(@Param("ids") Collection<UUID> ids);

  /** One patch change's label as a projection returns it. */
  interface LabelRow {

    /**
     * The patch change's id.
     *
     * @return the id
     */
    UUID getId();

    /**
     * The patch change's label.
     *
     * @return the label
     */
    String getLabel();
  }

  /**
   * Returns the ids of the admins who triggered a patch change or ended its home-location phase
   * before {@code cutoff}, the candidates of the name retention (REQ-DATA-047).
   *
   * @param cutoff the oldest act whose admin id is kept
   * @param sentinel {@code HandleAnonymisation#SENTINEL_ID}
   * @return the distinct admin ids
   */
  @Query(
      value =
          """
          SELECT triggered_by FROM patch_change
          WHERE triggered_at < :cutoff AND triggered_by IS NOT NULL AND triggered_by <> :sentinel
          UNION
          SELECT phase_ended_by FROM patch_change
          WHERE phase_ended_at < :cutoff AND phase_ended_by IS NOT NULL
            AND phase_ended_by <> :sentinel
          """,
      nativeQuery = true)
  List<UUID> findActorsBefore(@Param("cutoff") Instant cutoff, @Param("sentinel") UUID sentinel);

  /**
   * Replaces the ids of {@code actors} that triggered a patch change or ended its phase before
   * {@code cutoff} with {@code sentinel} (REQ-DATA-047).
   *
   * @param actors the ids of deleted accounts
   * @param cutoff the oldest act whose admin id is kept
   * @param sentinel {@code HandleAnonymisation#SENTINEL_ID}
   * @return the number of patch changes changed
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      value =
          """
          UPDATE patch_change SET
            triggered_by = CASE WHEN triggered_at < :cutoff AND triggered_by IN (:actors)
                                THEN :sentinel ELSE triggered_by END,
            phase_ended_by = CASE WHEN phase_ended_at < :cutoff AND phase_ended_by IN (:actors)
                                  THEN :sentinel ELSE phase_ended_by END
          WHERE (triggered_at < :cutoff AND triggered_by IN (:actors))
             OR (phase_ended_at < :cutoff AND phase_ended_by IN (:actors))
          """,
      nativeQuery = true)
  int replaceActorsBefore(
      @Param("actors") Collection<UUID> actors,
      @Param("cutoff") Instant cutoff,
      @Param("sentinel") UUID sentinel);

  /**
   * Finds the live time of the newest patch change that is live.
   *
   * @param now the time to ask for
   * @return the live time, or nothing when none went live yet
   */
  @Query("SELECT max(p.liveAt) FROM PatchChange p WHERE p.liveAt <= :now")
  Optional<Instant> findLatestLiveTime(@Param("now") Instant now);
}
