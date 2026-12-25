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

import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.NativeQuery;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** Spring Data repository for the running shares and the codes ever handed out. */
@Repository
public interface ShareRepository extends JpaRepository<Share, UUID> {

  /**
   * Finds the share running under a code.
   *
   * @param code the code in its stored form
   * @return the share
   */
  Optional<Share> findByCode(String code);

  /**
   * Finds the share of a target.
   *
   * @param kind the target's kind
   * @param targetId the target's id
   * @return the share
   */
  Optional<Share> findByKindAndTargetId(ShareKind kind, UUID targetId);

  /**
   * Finds the shares of some targets.
   *
   * @param kind the targets' kind
   * @param targetIds the targets' ids
   * @return the shares, in no particular order
   */
  List<Share> findByKindAndTargetIdIn(ShareKind kind, Collection<UUID> targetIds);

  /**
   * Takes a code out of the space of unused ones, for good.
   *
   * @param code the drawn code
   * @return {@code 1} when the code was unused, {@code 0} when it was handed out before
   */
  @Modifying
  @Query(
      value = "INSERT INTO issued_share_code (code) VALUES (:code) ON CONFLICT (code) DO NOTHING",
      nativeQuery = true)
  int issue(@Param("code") String code);

  /**
   * Stores a share unless its target has one.
   *
   * @param id the share's id
   * @param code the issued code
   * @param kind the name of the target's {@link ShareKind}
   * @param targetId the target's id
   * @param ownerId the member who shares it
   * @return {@code 1} when the share was stored, {@code 0} when the target has a share already
   */
  @Modifying
  @Query(
      value =
          """
          INSERT INTO share_code (id, code, kind, target_id, owner_id)
          VALUES (:id, :code, :kind, :targetId, :ownerId)
          ON CONFLICT (kind, target_id) DO NOTHING
          """,
      nativeQuery = true)
  int insertIfUnshared(
      @Param("id") UUID id,
      @Param("code") String code,
      @Param("kind") String kind,
      @Param("targetId") UUID targetId,
      @Param("ownerId") UUID ownerId);

  /**
   * Deletes the share of a target.
   *
   * @param kind the target's kind
   * @param targetId the target's id
   * @return {@code 1} when a share ran, {@code 0} otherwise
   */
  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query("DELETE FROM Share s WHERE s.kind = :kind AND s.targetId = :targetId")
  int deleteByTarget(@Param("kind") ShareKind kind, @Param("targetId") UUID targetId);

  /**
   * Deletes every share of one kind that a member runs.
   *
   * @param kind the name of the {@link ShareKind}
   * @param ownerId the member
   * @return the targets that were shared
   */
  @NativeQuery(
      "DELETE FROM share_code WHERE kind = :kind AND owner_id = :ownerId RETURNING target_id")
  List<UUID> deleteByOwner(@Param("kind") String kind, @Param("ownerId") UUID ownerId);
}
