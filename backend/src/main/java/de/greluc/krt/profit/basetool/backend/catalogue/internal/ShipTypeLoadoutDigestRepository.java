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

/** Spring Data repository for the digests of the ship types' loadout port trees (REQ-P4K-040). */
@Repository
public interface ShipTypeLoadoutDigestRepository
    extends JpaRepository<ShipTypeLoadoutDigest, UUID> {

  /**
   * Reads every stored digest without placing it in the persistence context, so the run can replace
   * a digest by deleting and inserting it.
   *
   * @return one entry per ship type with a stored digest
   */
  @Query("SELECT d.shipTypeId AS shipTypeId, d.digest AS digest FROM ShipTypeLoadoutDigest d")
  List<StoredDigest> findAllDigests();

  /**
   * Deletes the digests of some ship types; a bulk delete, so it runs before their new digests are
   * inserted.
   *
   * @param shipTypeIds the ship types; never empty
   * @return the digests deleted
   */
  @Modifying(flushAutomatically = true)
  @Query("DELETE FROM ShipTypeLoadoutDigest d WHERE d.shipTypeId IN :shipTypeIds")
  int deleteDigests(@Param("shipTypeIds") Collection<UUID> shipTypeIds);

  /**
   * Deletes the digests of every ship type a complete loadouts kind no longer lists.
   *
   * @param shipTypeIds the ship types the run stored a tree for; never empty
   * @return the digests deleted
   */
  @Modifying(flushAutomatically = true)
  @Query("DELETE FROM ShipTypeLoadoutDigest d WHERE d.shipTypeId NOT IN :shipTypeIds")
  int deleteDigestsExcept(@Param("shipTypeIds") Collection<UUID> shipTypeIds);

  /** A stored digest as {@link #findAllDigests} reads it. */
  interface StoredDigest {

    /**
     * Returns the ship type whose tree the digest describes.
     *
     * @return the ship type's id
     */
    UUID getShipTypeId();

    /**
     * Returns the digest.
     *
     * @return the 32-byte SHA-256 digest
     */
    byte[] getDigest();
  }
}
