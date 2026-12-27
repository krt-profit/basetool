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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Reads and purges the exchange write journal (REQ-XCH-021, REQ-XCH-022). */
public interface ExchangeJournalRepository extends JpaRepository<ExchangeJournalEntry, UUID> {

  /**
   * The first key of the two-key advisory locks on a member's undos, {@code XUND}; theirs alone.
   */
  int UNDO_LOCK_SPACE = 0x58554E44;

  /**
   * Waits for a running undo of the member's entries and holds the next one off until the
   * transaction ends.
   *
   * @param userId the member
   * @return {@code 1}
   */
  @Query(
      value =
          "SELECT 1 FROM pg_advisory_xact_lock("
              + UNDO_LOCK_SPACE
              + ", hashtext(CAST(:userId AS text)))",
      nativeQuery = true)
  int lockUndo(@Param("userId") UUID userId);

  /**
   * Counts a client's removals of a member's entries of one resource since a point in time, leaving
   * out the ones the member undid.
   *
   * @param userId the member
   * @param clientId the client
   * @param resource the resource
   * @param since the start of the window
   * @return the number of removals
   */
  @Query(
      """
      SELECT COUNT(j) FROM ExchangeJournalEntry j
      WHERE j.userId = :userId AND j.clientId = :clientId AND j.resource = :resource
        AND j.removal = true AND j.undoneAt IS NULL AND j.recordedAt >= :since
      """)
  long countRemovals(
      @Param("userId") UUID userId,
      @Param("clientId") String clientId,
      @Param("resource") ExchangeResource resource,
      @Param("since") Instant since);

  /**
   * Counts a client's org-stock removals by one writer out of one pool since a point in time,
   * leaving out the ones undone.
   *
   * @param userId the writer
   * @param clientId the client
   * @param pool the pool's org unit, as text
   * @param since the start of the window
   * @return the number of removals
   */
  @Query(
      value =
          """
          SELECT COUNT(*) FROM exchange_journal
          WHERE user_id = :userId AND client_id = :clientId AND resource = 'ORG_STOCK'
            AND removal AND undone_at IS NULL AND recorded_at >= :since
            AND CAST(before_state AS jsonb) ->> 'poolUnitId' = :pool
          """,
      nativeQuery = true)
  long countPoolRemovals(
      @Param("userId") UUID userId,
      @Param("clientId") String clientId,
      @Param("pool") String pool,
      @Param("since") Instant since);

  /**
   * Lists a client's writes to a member's entries since a point in time that are not undone, newest
   * first, the order an undo walks them. Writes of loadout notes are left out, since no undo covers
   * them (REQ-LXCH-008).
   *
   * @param userId the member
   * @param clientId the client
   * @param since the point in time
   * @return the writes
   */
  @Query(
      """
      SELECT j FROM ExchangeJournalEntry j
      WHERE j.userId = :userId AND j.clientId = :clientId AND j.undoneAt IS NULL
        AND j.recordedAt >= :since
        AND j.resource <> ExchangeResource.LOADOUT_NOTE
      ORDER BY j.seq DESC
      """)
  List<ExchangeJournalEntry> findUndoable(
      @Param("userId") UUID userId,
      @Param("clientId") String clientId,
      @Param("since") Instant since);

  /**
   * Lists a client's writes to a member's loadouts, active marks and loadout notes that are not
   * undone.
   *
   * @param userId the member
   * @param clientId the client
   * @return the writes, newest first
   */
  @Query(
      """
      SELECT j FROM ExchangeJournalEntry j
      WHERE j.userId = :userId AND j.clientId = :clientId AND j.undoneAt IS NULL
        AND j.resource IN (ExchangeResource.LOADOUT, ExchangeResource.LOADOUT_NOTE)
      ORDER BY j.seq DESC
      """)
  List<ExchangeJournalEntry> findLoadoutWrites(
      @Param("userId") UUID userId, @Param("clientId") String clientId);

  /**
   * Sets {@code undoneAt} on the listed entries in one statement, so an undo can mark them even
   * after a clearing update detached the entries it loaded; entities already loaded keep their old
   * value.
   *
   * @param ids the journal entries an undo restored
   * @param undoneAt the time of the undo
   * @return how many rows were updated
   */
  @Modifying
  @Query("UPDATE ExchangeJournalEntry j SET j.undoneAt = :undoneAt WHERE j.id IN :ids")
  int markUndone(@Param("ids") Collection<UUID> ids, @Param("undoneAt") Instant undoneAt);

  /**
   * Keeps on an undone entry how far its undo moved a ship's active mark (REQ-LXCH-008).
   *
   * @param id the journal entry
   * @param shipId the ship
   * @param found the mark's counter before the first move the undo took back
   * @param left its counter after the undo
   * @return how many rows were updated
   */
  @Modifying
  @Query(
      """
      UPDATE ExchangeJournalEntry j
      SET j.undoMarkShipId = :shipId, j.undoMarkFound = :found, j.undoMarkLeft = :left
      WHERE j.id = :id
      """)
  int keepUndoneMark(
      @Param("id") UUID id,
      @Param("shipId") UUID shipId,
      @Param("found") long found,
      @Param("left") long left);

  /**
   * Lists how the undos of any client's writes moved the active marks of some of a member's ships.
   *
   * @param userId the member
   * @param shipIds the ships
   * @return one row per undo and ship
   */
  @Query(
      """
      SELECT j.undoMarkShipId AS shipId, j.undoMarkFound AS found, j.undoMarkLeft AS left
      FROM ExchangeJournalEntry j
      WHERE j.userId = :userId AND j.undoMarkShipId IN :shipIds
      """)
  List<UndoneMark> findUndoneMarks(
      @Param("userId") UUID userId, @Param("shipIds") Collection<UUID> shipIds);

  /** How one undo moved the active mark of a ship. */
  interface UndoneMark {

    /**
     * Returns the ship.
     *
     * @return the ship's id
     */
    UUID getShipId();

    /**
     * Returns the mark's counter before the first move the undo took back.
     *
     * @return the counter
     */
    long getFound();

    /**
     * Returns the mark's counter after the undo.
     *
     * @return the counter
     */
    long getLeft();
  }

  /**
   * Deletes every entry recorded before a cutoff.
   *
   * @param cutoff the oldest write still kept
   * @return the number of entries deleted
   */
  @Modifying
  @Query(value = "DELETE FROM exchange_journal WHERE recorded_at < :cutoff", nativeQuery = true)
  int deleteRecordedBefore(@Param("cutoff") Instant cutoff);

  /**
   * Lists a member's entries in the order they were written.
   *
   * @param userId the member
   * @return the entries
   */
  List<ExchangeJournalEntry> findAllByUserIdOrderByRecordedAtAsc(UUID userId);

  /**
   * Lists a client's latest writes to a member's entries.
   *
   * @param userId the member
   * @param clientId the client
   * @return at most ten writes, newest first
   */
  List<ExchangeJournalEntry> findTop10ByUserIdAndClientIdOrderByRecordedAtDescSeqDesc(
      UUID userId, String clientId);

  /**
   * Finds a client's first write to one entry of a member since a point in time.
   *
   * @param userId the member
   * @param clientId the client
   * @param resource the resource
   * @param entityKey the entry's key
   * @param since the point in time
   * @return the first write, or empty
   */
  @Query(
      "SELECT e FROM ExchangeJournalEntry e WHERE e.userId = :userId AND e.clientId = :clientId"
          + " AND e.resource = :resource AND e.entityKey = :entityKey AND e.recordedAt > :since"
          + " ORDER BY e.recordedAt ASC, e.seq ASC LIMIT 1")
  Optional<ExchangeJournalEntry> findFirstWriteAfter(
      @Param("userId") UUID userId,
      @Param("clientId") String clientId,
      @Param("resource") ExchangeResource resource,
      @Param("entityKey") String entityKey,
      @Param("since") Instant since);

  /**
   * What the bulk undo queries count: the writes that are not undone and the running shares the
   * client started. A {@code null} parameter matches everything but the loadout notes, which an
   * admin does not learn of (REQ-LXCH-008).
   */
  String BULK_SCOPE =
      """
      FROM (
        SELECT user_id, installation_key, resource FROM exchange_journal
        WHERE client_id = :clientId AND undone_at IS NULL AND recorded_at >= :since
          AND resource <> 'LOADOUT_NOTE'
        UNION ALL
        SELECT user_id, installation_key, 'LOADOUT' FROM exchange_share_origin
        WHERE client_id = :clientId AND created_at >= :since) undoable
      WHERE (CAST(:installationKey AS VARCHAR) IS NULL OR installation_key = :installationKey)
        AND (CAST(:resource AS VARCHAR) IS NULL OR resource = :resource)
      """;

  /**
   * Lists the members with something of a client in a bulk undo's scope.
   *
   * @param clientId the client
   * @param since the start of the span
   * @param installationKey the one installation, or {@code null} for all
   * @param resource the one resource's name, or {@code null} for all
   * @return the members, ordered by id
   */
  @Query(value = "SELECT DISTINCT user_id " + BULK_SCOPE + " ORDER BY user_id", nativeQuery = true)
  List<UUID> findUndoableMembers(
      @Param("clientId") String clientId,
      @Param("since") Instant since,
      @Param("installationKey") @Nullable String installationKey,
      @Param("resource") @Nullable String resource);

  /**
   * Counts what a bulk undo's scope holds of a client.
   *
   * @param clientId the client
   * @param since the start of the span
   * @param installationKey the one installation, or {@code null} for all
   * @param resource the one resource's name, or {@code null} for all
   * @return how many there are
   */
  @Query(value = "SELECT COUNT(*) " + BULK_SCOPE, nativeQuery = true)
  long countUndoable(
      @Param("clientId") String clientId,
      @Param("since") Instant since,
      @Param("installationKey") @Nullable String installationKey,
      @Param("resource") @Nullable String resource);

  /**
   * Counts what a client did since a point in time and an undo would take back, per member and
   * installation, for choosing one installation to undo.
   *
   * @param clientId the client
   * @param since the start of the span
   * @return one row per member and installation
   */
  @Query(
      value =
          """
          SELECT user_id AS userId, installation_key AS installationKey, COUNT(*) AS entries
          FROM (
            SELECT user_id, installation_key FROM exchange_journal
            WHERE client_id = :clientId AND undone_at IS NULL AND recorded_at >= :since
              AND resource <> 'LOADOUT_NOTE'
            UNION ALL
            SELECT user_id, installation_key FROM exchange_share_origin
            WHERE client_id = :clientId AND created_at >= :since) undoable
          GROUP BY user_id, installation_key
          ORDER BY COUNT(*) DESC, user_id, installation_key
          LIMIT 500
          """,
      nativeQuery = true)
  List<InstallationWrites> countUndoableByInstallation(
      @Param("clientId") String clientId, @Param("since") Instant since);

  /** One member's installation and how many of its writes are not undone. */
  interface InstallationWrites {

    /**
     * Returns the member.
     *
     * @return the member's id
     */
    UUID getUserId();

    /**
     * Returns the installation's key thumbprint.
     *
     * @return the thumbprint
     */
    String getInstallationKey();

    /**
     * Returns how many writes are not undone.
     *
     * @return the count
     */
    long getEntries();
  }

  /**
   * Returns every key the blueprint journal holds.
   *
   * @return the distinct blueprint entity keys
   */
  @Query(
      value = "SELECT DISTINCT entity_key FROM exchange_journal WHERE resource = 'BLUEPRINT'",
      nativeQuery = true)
  List<String> findBlueprintEntityKeys();

  /**
   * Moves the blueprint journal from one product key to another, the {@code productKey} of its
   * recorded states included (REQ-XCH-015).
   *
   * @param from the name key
   * @param to the GUID key
   * @return the entries moved
   */
  @Modifying
  @Query(
      value =
          "UPDATE exchange_journal SET entity_key = :to, before_state = CASE WHEN before_state IS"
              + " NULL THEN NULL ELSE CAST(jsonb_set(CAST(before_state AS jsonb), '{productKey}',"
              + " to_jsonb(CAST(:to AS text))) AS text) END, after_state = CASE WHEN after_state IS"
              + " NULL THEN NULL ELSE CAST(jsonb_set(CAST(after_state AS jsonb), '{productKey}',"
              + " to_jsonb(CAST(:to AS text))) AS text) END WHERE resource = 'BLUEPRINT' AND"
              + " entity_key = :from",
      nativeQuery = true)
  int moveBlueprintKey(@Param("from") String from, @Param("to") String to);
}
