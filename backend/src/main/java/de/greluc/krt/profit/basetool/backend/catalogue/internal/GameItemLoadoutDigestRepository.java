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

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** Spring Data repository for the digests of the items' loadout port trees (REQ-P4K-101). */
@Repository
public interface GameItemLoadoutDigestRepository
    extends JpaRepository<GameItemLoadoutDigest, UUID> {

  /**
   * Reads every stored digest without placing it in the persistence context, so the run can replace
   * a digest by deleting and inserting it.
   *
   * @return one entry per item with a stored digest
   */
  @Query("SELECT d.gameItemId AS gameItemId, d.digest AS digest FROM GameItemLoadoutDigest d")
  List<StoredDigest> findAllDigests();

  /**
   * Deletes the digests of some items; a bulk delete, so it runs before their new digests are
   * inserted.
   *
   * @param gameItemIds the items; never empty
   * @return the digests deleted
   */
  @Modifying(flushAutomatically = true)
  @Query("DELETE FROM GameItemLoadoutDigest d WHERE d.gameItemId IN :gameItemIds")
  int deleteDigests(@Param("gameItemIds") Collection<UUID> gameItemIds);

  /** A stored digest as {@link #findAllDigests} reads it. */
  interface StoredDigest {

    /**
     * Returns the item whose tree the digest describes.
     *
     * @return the item's id
     */
    UUID getGameItemId();

    /**
     * Returns the digest.
     *
     * @return the 32-byte SHA-256 digest
     */
    byte[] getDigest();
  }
}
