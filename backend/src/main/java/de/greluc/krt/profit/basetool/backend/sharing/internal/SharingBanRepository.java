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

package de.greluc.krt.profit.basetool.backend.sharing.internal;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Spring Data repository for the sharing bans, with the lock that orders a member's new shares and
 * a ban.
 */
@Repository
public interface SharingBanRepository extends JpaRepository<SharingBanRow, UUID> {

  /** The advisory-lock space of the per-member sharing locks, {@code SHRB} in ASCII. */
  int MEMBER_SHARING_LOCK_SPACE = 0x53485242;

  /**
   * Takes a member's sharing lock for the transaction, together with other shares of the member.
   *
   * @param key the member's lock key; two members may have the same one, which only makes them wait
   * @return always {@code 1}
   */
  @Query(
      value = "SELECT 1 FROM pg_advisory_xact_lock_shared(" + MEMBER_SHARING_LOCK_SPACE + ", :key)",
      nativeQuery = true)
  int lockForSharing(@Param("key") int key);

  /**
   * Takes a member's sharing lock for the transaction alone.
   *
   * @param key the member's lock key
   * @return always {@code 1}
   */
  @Query(
      value = "SELECT 1 FROM pg_advisory_xact_lock(" + MEMBER_SHARING_LOCK_SPACE + ", :key)",
      nativeQuery = true)
  int lockForBan(@Param("key") int key);

  /**
   * Tells whether a member is banned, by the committed state and this transaction's own.
   *
   * @param userId the member
   * @return {@code true} when a ban is stored
   */
  @Query("SELECT COUNT(b) > 0 FROM SharingBanRow b WHERE b.userId = :userId")
  boolean isBanned(@Param("userId") UUID userId);

  /**
   * Stores a ban unless the member has one.
   *
   * @param userId the member
   * @return {@code 1} when the ban was stored, {@code 0} when the member was banned already
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      value = "INSERT INTO sharing_ban (user_id) VALUES (:userId) ON CONFLICT (user_id) DO NOTHING",
      nativeQuery = true)
  int insertIfFree(@Param("userId") UUID userId);

  /**
   * Deletes a member's ban.
   *
   * @param userId the member
   * @return {@code 1} when the member was banned, {@code 0} otherwise
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("DELETE FROM SharingBanRow b WHERE b.userId = :userId")
  int deleteOf(@Param("userId") UUID userId);

  /**
   * Lists the bans, the latest first.
   *
   * @param page the page without a sort
   * @return the bans
   */
  @Query("SELECT b FROM SharingBanRow b ORDER BY b.bannedAt DESC, b.userId")
  Page<SharingBanRow> findLatest(Pageable page);
}
