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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Reads and stores the default mounts of the items per vehicle (REQ-P4K-084). */
public interface GameItemDefaultMountRepository
    extends JpaRepository<GameItemDefaultMount, GameItemDefaultMount.Key> {

  /**
   * Reads every stored row without loading an entity.
   *
   * @return one entry per item and vehicle
   */
  @Query(
      "SELECT m.gameItemId AS gameItemId, m.vehicleGuid AS vehicleGuid,"
          + " m.editableMounts AS editableMounts, m.fixedMounts AS fixedMounts,"
          + " m.p4kValueOrigin AS p4kValueOrigin FROM GameItemDefaultMount m")
  @NotNull
  List<StoredMount> findAllMounts();

  /**
   * Reads the stored rows of one item without loading an entity.
   *
   * @param gameItemId the item
   * @return one entry per vehicle
   */
  @Query(
      "SELECT m.gameItemId AS gameItemId, m.vehicleGuid AS vehicleGuid,"
          + " m.editableMounts AS editableMounts, m.fixedMounts AS fixedMounts,"
          + " m.p4kValueOrigin AS p4kValueOrigin FROM GameItemDefaultMount m"
          + " WHERE m.gameItemId = :gameItemId")
  @NotNull
  List<StoredMount> findMounts(@Param("gameItemId") @NotNull UUID gameItemId);

  /**
   * Deletes every row of some items in one statement.
   *
   * @param gameItemIds the items whose rows go; never empty
   * @return the number of deleted rows
   */
  @Modifying(flushAutomatically = true)
  @Query("DELETE FROM GameItemDefaultMount m WHERE m.gameItemId IN :gameItemIds")
  int deleteByItems(@Param("gameItemIds") @NotNull Collection<UUID> gameItemIds);

  /** One stored row: an item's mounts on one vehicle. */
  interface StoredMount {

    /**
     * Returns the mounted item.
     *
     * @return the item's id
     */
    UUID getGameItemId();

    /**
     * Returns the vehicle.
     *
     * @return the vehicle's P4K GUID
     */
    UUID getVehicleGuid();

    /**
     * Returns the mounts on a port flagged editable.
     *
     * @return the count
     */
    int getEditableMounts();

    /**
     * Returns the mounts on a port flagged uneditable.
     *
     * @return the count
     */
    int getFixedMounts();

    /**
     * Returns the origin of the counts.
     *
     * @return the origin, {@code null} for a row no APPLY attested
     */
    @Nullable
    P4kValueOrigin getP4kValueOrigin();
  }
}
