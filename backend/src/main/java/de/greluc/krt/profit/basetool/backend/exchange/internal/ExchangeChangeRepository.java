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

import de.greluc.krt.profit.basetool.backend.kernel.UuidArrayLiteral;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Reads and purges the trigger-written exchange change feed, and re-announces the ships of a ship
 * type through the same database function its trigger uses (REQ-XCH-013, REQ-XCH-017, ADR-0224).
 */
public interface ExchangeChangeRepository extends JpaRepository<ExchangeChange, Long> {

  /**
   * Brings every ship of a ship type, of every member, into the ship feed again, each at most once
   * per writing transaction, through {@code exchange_record_ship_type_ships} (V462). Runs in the
   * caller's writing transaction.
   *
   * @param shipTypeId the ship type
   * @return how many ships this call announced
   */
  @Query(value = "SELECT exchange_record_ship_type_ships(:shipTypeId)", nativeQuery = true)
  int announceShipsOfType(@Param("shipTypeId") UUID shipTypeId);

  /**
   * Brings every loadout on ships and loaners of a ship type, of every member, into the loadout
   * feed again, each at most once per writing transaction, through {@code
   * exchange_record_ship_type_loadouts}. Runs in the caller's writing transaction.
   *
   * @param shipTypeId the ship type
   * @return how many loadouts this call announced
   */
  @Query(value = "SELECT exchange_record_ship_type_loadouts(:shipTypeId)", nativeQuery = true)
  int announceLoadoutsOfType(@Param("shipTypeId") UUID shipTypeId);

  /**
   * Brings some loadouts, of any member, into the loadout feed again, each at most once per writing
   * transaction, through {@code exchange_record_loadouts}. Runs in the caller's writing
   * transaction.
   *
   * @param loadoutIds the loadouts, a {@code uuid[]} literal ({@link UuidArrayLiteral})
   * @return how many loadouts this call announced
   */
  @Query(value = "SELECT exchange_record_loadouts(CAST(:loadoutIds AS UUID[]))", nativeQuery = true)
  int announceLoadouts(@Param("loadoutIds") String loadoutIds);

  /**
   * Returns the oldest transaction id still running; every entry of a lower one is final.
   *
   * @return the watermark
   */
  @Query(
      value = "SELECT CAST(CAST(pg_snapshot_xmin(pg_current_snapshot()) AS text) AS bigint)",
      nativeQuery = true)
  long watermark();

  /**
   * Returns the feed position of the last entry older than a cutoff.
   *
   * @param cutoff the oldest change still kept
   * @return the position, empty when no entry is that old
   */
  @Query(
      value =
          """
          SELECT tx, seq FROM exchange_change WHERE changed_at < :cutoff
          ORDER BY tx DESC, seq DESC LIMIT 1
          """,
      nativeQuery = true)
  Optional<Position> lastPositionBefore(@Param("cutoff") Instant cutoff);

  /**
   * Deletes every entry up to and including a feed position.
   *
   * @param tx the position's transaction id
   * @param seq the position's sequence number
   * @return the number of entries deleted
   */
  @Modifying
  @Query(value = "DELETE FROM exchange_change WHERE (tx, seq) <= (:tx, :seq)", nativeQuery = true)
  int deleteThrough(@Param("tx") long tx, @Param("seq") long seq);

  /**
   * Lists a member's entries in sequence order.
   *
   * @param userId the member
   * @return the entries
   */
  List<ExchangeChange> findAllByUserIdOrderBySeqAsc(UUID userId);

  /**
   * Returns the keys of some resources that changed after a feed position and below the watermark,
   * each once with its latest entry, in the order of those entries.
   *
   * @param userId the member
   * @param resources the resource names, whose keys name the same entities; never empty
   * @param tx the position's transaction id
   * @param seq the position's sequence number
   * @param watermark the oldest transaction id still running
   * @param limit the most keys to return
   * @return the changed keys
   */
  @Query(
      value =
          """
          SELECT latest.entity_key AS entityKey, latest.tx AS tx, latest.seq AS seq
          FROM (SELECT DISTINCT ON (c.entity_key) c.entity_key, c.tx, c.seq
                FROM exchange_change c
                WHERE c.user_id = :userId AND c.resource IN (:resources)
                  AND (c.tx, c.seq) > (:tx, :seq) AND c.tx < :watermark
                ORDER BY c.entity_key, c.tx DESC, c.seq DESC) latest
          ORDER BY latest.tx, latest.seq
          LIMIT :limit
          """,
      nativeQuery = true)
  List<ChangedKey> findChangedKeys(
      @Param("userId") UUID userId,
      @Param("resources") Collection<String> resources,
      @Param("tx") long tx,
      @Param("seq") long seq,
      @Param("watermark") long watermark,
      @Param("limit") int limit);

  /**
   * Returns the org-stock lot keys of the given units' pools that changed after a feed position and
   * below the watermark, each once with its latest entry, in the order of those entries
   * (REQ-XCH-042).
   *
   * @param units the units whose pools are read; never empty
   * @param tx the position's transaction id
   * @param seq the position's sequence number
   * @param watermark the oldest transaction id still running
   * @param limit the most keys to return
   * @return the changed keys
   */
  @Query(
      value =
          """
          SELECT latest.entity_key AS entityKey, latest.tx AS tx, latest.seq AS seq
          FROM (SELECT DISTINCT ON (c.entity_key) c.entity_key, c.tx, c.seq
                FROM exchange_change c
                WHERE c.org_unit_id IN (:units) AND c.resource = 'ORG_STOCK'
                  AND (c.tx, c.seq) > (:tx, :seq) AND c.tx < :watermark
                ORDER BY c.entity_key, c.tx DESC, c.seq DESC) latest
          ORDER BY latest.tx, latest.seq
          LIMIT :limit
          """,
      nativeQuery = true)
  List<ChangedKey> findChangedOrgKeys(
      @Param("units") Collection<UUID> units,
      @Param("tx") long tx,
      @Param("seq") long seq,
      @Param("watermark") long watermark,
      @Param("limit") int limit);

  /**
   * Returns the job orders announced after a feed position and below the watermark in the logs of
   * the given units or in the member's own log, each once with its latest such entry, in the order
   * of those entries (REQ-OXCH-003).
   *
   * @param units the units whose logs are read; may be empty
   * @param userId the member whose own log is read
   * @param tx the position's transaction id
   * @param seq the position's sequence number
   * @param watermark the oldest transaction id still running
   * @param limit the most keys to return
   * @return the announced keys with the instant of their latest entry
   */
  default List<AnnouncedKey> findAnnouncedJobOrders(
      Collection<UUID> units, UUID userId, long tx, long seq, long watermark, int limit) {
    return findAnnouncedJobOrdersByArray(
        UuidArrayLiteral.of(units), userId, tx, seq, watermark, limit);
  }

  /**
   * Returns the job orders announced after a feed position, the units given as one array literal.
   *
   * @param units the units whose logs are read, as a PostgreSQL {@code uuid[]} literal
   * @param userId the member whose own log is read
   * @param tx the position's transaction id
   * @param seq the position's sequence number
   * @param watermark the oldest transaction id still running
   * @param limit the most keys to return
   * @return the announced keys with the instant of their latest entry
   */
  @Query(
      value =
          """
          SELECT latest.entity_key AS entityKey, latest.tx AS tx, latest.seq AS seq,
                 latest.changed_at AS changedAt
          FROM (SELECT DISTINCT ON (c.entity_key) c.entity_key, c.tx, c.seq, c.changed_at
                FROM exchange_change c
                WHERE c.resource = 'JOB_ORDER'
                  AND (c.org_unit_id = ANY (CAST(:units AS UUID[])) OR c.user_id = :userId)
                  AND (c.tx, c.seq) > (:tx, :seq) AND c.tx < :watermark
                ORDER BY c.entity_key, c.tx DESC, c.seq DESC) latest
          ORDER BY latest.tx, latest.seq
          LIMIT :limit
          """,
      nativeQuery = true)
  List<AnnouncedKey> findAnnouncedJobOrdersByArray(
      @Param("units") String units,
      @Param("userId") UUID userId,
      @Param("tx") long tx,
      @Param("seq") long seq,
      @Param("watermark") long watermark,
      @Param("limit") int limit);

  /**
   * Returns when and by whom the given entries were written, for member and org-stock entries
   * alike.
   *
   * @param seqs the entries' sequence numbers
   * @return one origin per entry found
   */
  @Query(
      value =
          """
          SELECT seq, changed_at AS changedAt, source_channel AS sourceChannel,
                 source_client AS sourceClient, source_key AS sourceKey,
                 source_patch_change AS sourcePatchChange
          FROM exchange_change WHERE seq IN (:seqs)
          """,
      nativeQuery = true)
  List<Origin> findOrigins(@Param("seqs") Collection<Long> seqs);

  /**
   * Returns the latest entry of one key, the one that tells who changed it last.
   *
   * @param userId the member
   * @param resource the resource name
   * @param entityKey the key
   * @return the latest entry, or empty when the key has none left
   */
  @Query(
      value =
          """
          SELECT * FROM exchange_change
          WHERE user_id = :userId AND resource = :resource AND entity_key = :entityKey
          ORDER BY tx DESC, seq DESC LIMIT 1
          """,
      nativeQuery = true)
  Optional<ExchangeChange> findLatestForKey(
      @Param("userId") UUID userId,
      @Param("resource") String resource,
      @Param("entityKey") String entityKey);

  /**
   * Returns the latest org-stock entry that names one shared row as written, ignoring the lot-level
   * re-announces that name no row (REQ-PATCH-057).
   *
   * @param orgUnitId the unit whose pool feed holds the entries
   * @param rowId the shared row
   * @return the latest entry, or empty when the unit's feed names the row in none
   */
  @Query(
      value =
          """
          SELECT * FROM exchange_change
          WHERE org_unit_id = :orgUnitId AND resource = 'ORG_STOCK' AND org_entry_id = :rowId
          ORDER BY tx DESC, seq DESC LIMIT 1
          """,
      nativeQuery = true)
  Optional<ExchangeChange> findLatestForOrgEntry(
      @Param("orgUnitId") UUID orgUnitId, @Param("rowId") UUID rowId);

  /**
   * Returns the latest retained feed epoch of every requested key in one scalar batch.
   *
   * @param userId the member
   * @param resource the existing feed resource name
   * @param entityKeys the nonempty physical key selection
   * @return current latest positions; a missing key retains the ordinary changed-afterwards result
   */
  @Query(
      value =
          """
          SELECT DISTINCT ON (entity_key) entity_key AS entityKey, tx AS tx, seq AS seq
          FROM exchange_change
          WHERE user_id = :userId AND resource = :resource AND entity_key IN (:entityKeys)
          ORDER BY entity_key, tx DESC, seq DESC
          """,
      nativeQuery = true)
  List<ChangedKey> findLatestForKeys(
      @Param("userId") UUID userId,
      @Param("resource") String resource,
      @Param("entityKeys") Collection<String> entityKeys);

  /** A feed position as a native query returns it. */
  interface Position {

    /**
     * The writing transaction's id.
     *
     * @return the id
     */
    long getTx();

    /**
     * The sequence number.
     *
     * @return the number
     */
    long getSeq();
  }

  /** When and through which channel an entry was written, as a native query returns it. */
  interface Origin {

    /**
     * The entry's sequence number.
     *
     * @return the number
     */
    long getSeq();

    /**
     * When the entry was written.
     *
     * @return the time
     */
    Instant getChangedAt();

    /**
     * The writing channel: {@code web}, {@code app}, {@code client}, {@code system} or {@code
     * patch}.
     *
     * @return the channel
     */
    String getSourceChannel();

    /**
     * The registry client id when a client wrote it.
     *
     * @return the client id, or {@code null}
     */
    String getSourceClient();

    /**
     * The installation's key thumbprint when a client wrote it.
     *
     * @return the thumbprint, or {@code null}
     */
    String getSourceKey();

    /**
     * The patch change whose trigger wrote it (REQ-PATCH-007).
     *
     * @return the patch change's id, or {@code null} for every other channel
     */
    UUID getSourcePatchChange();
  }

  /** A changed key with the position of its latest entry. */
  interface ChangedKey extends Position {

    /**
     * The entity's key within the resource.
     *
     * @return the key
     */
    String getEntityKey();
  }

  /** A changed key with the position and the instant of its latest entry. */
  interface AnnouncedKey extends ChangedKey {

    /**
     * When the latest entry was written.
     *
     * @return the time
     */
    Instant getChangedAt();
  }

  /**
   * Returns every key the blueprint feed has recorded.
   *
   * @return the distinct blueprint entity keys
   */
  @Query(
      value = "SELECT DISTINCT entity_key FROM exchange_change WHERE resource = 'BLUEPRINT'",
      nativeQuery = true)
  List<String> findBlueprintEntityKeys();

  /**
   * Moves the blueprint feed's entries from one product key to another, keeping their positions
   * (REQ-XCH-015).
   *
   * @param from the name key
   * @param to the GUID key
   * @return the entries moved
   */
  @Modifying
  @Query(
      value =
          "UPDATE exchange_change SET entity_key = :to"
              + " WHERE resource = 'BLUEPRINT' AND entity_key = :from",
      nativeQuery = true)
  int moveBlueprintKey(@Param("from") String from, @Param("to") String to);
}
