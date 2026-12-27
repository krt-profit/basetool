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
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** The client writes kept under their idempotency key (REQ-XCH-045). */
@Repository
public interface ExchangeKeyedWriteRepository extends JpaRepository<ExchangeKeyedWrite, UUID> {

  /**
   * The first key of the two-key advisory locks on idempotency keys, {@code XCKW}; theirs alone.
   */
  int KEY_LOCK_SPACE = 0x58434B57;

  /**
   * Takes the lock on one idempotency key of a member and client, which the transaction holds until
   * it ends, so a repeat waits for the write it repeats. Keys whose text hashes alike only wait for
   * each other.
   *
   * @param userId the member
   * @param clientId the client
   * @param idempotencyKey the key
   * @return always one
   */
  @Query(
      value =
          "SELECT 1 FROM pg_advisory_xact_lock("
              + KEY_LOCK_SPACE
              + ", hashtext(CAST(:userId AS text) || '|' || :clientId || '|' || :idempotencyKey))",
      nativeQuery = true)
  int lockKey(
      @Param("userId") UUID userId,
      @Param("clientId") String clientId,
      @Param("idempotencyKey") String idempotencyKey);

  /**
   * Finds the write a client kept under a key for a member.
   *
   * @param userId the member
   * @param clientId the client
   * @param idempotencyKey the key
   * @return the write, or empty when none is kept
   */
  Optional<ExchangeKeyedWrite> findByUserIdAndClientIdAndIdempotencyKey(
      UUID userId, String clientId, String idempotencyKey);

  /**
   * Deletes every write recorded before a cutoff.
   *
   * @param cutoff the oldest write still kept
   * @return the number of writes deleted
   */
  @Modifying
  @Query("DELETE FROM ExchangeKeyedWrite w WHERE w.recordedAt < :cutoff")
  int deleteRecordedBefore(@Param("cutoff") Instant cutoff);
}
