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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * The reads and writes of the loaner hide marks (REQ-HANGAR-044): set and clear a member's mark on
 * a loaner type, list a member's marks, and the moves of the ship-type merge (REQ-HANGAR-041).
 */
interface LoanerHideMarkRepository extends Repository<LoanerHideMark, LoanerHideMark.Key> {

  /**
   * Sets a member's mark on a loaner type unless it is set.
   *
   * @param owner the member
   * @param shipTypeId the loaner type
   * @param now when the type is hidden
   * @return {@code 1} when the mark was set, {@code 0} when it already was
   */
  @Modifying(flushAutomatically = true)
  @Query(
      value =
          """
          INSERT INTO hangar_loaner_hidden (owner_id, ship_type_id, hidden_at)
          VALUES (:owner, :shipTypeId, :now)
          ON CONFLICT (owner_id, ship_type_id) DO NOTHING
          """,
      nativeQuery = true)
  int hide(
      @Param("owner") UUID owner, @Param("shipTypeId") UUID shipTypeId, @Param("now") Instant now);

  /**
   * Clears a member's marks on the given loaner types.
   *
   * @param owner the member
   * @param shipTypeIds the loaner types, not empty
   * @return how many marks were cleared
   */
  @Modifying(flushAutomatically = true)
  @Query("DELETE FROM LoanerHideMark m WHERE m.ownerId = :owner AND m.shipTypeId IN :shipTypeIds")
  int show(@Param("owner") UUID owner, @Param("shipTypeIds") Collection<UUID> shipTypeIds);

  /**
   * Lists the loaner types a member hid.
   *
   * @param owner the member
   * @return the hidden types' ids
   */
  @Query("SELECT m.shipTypeId FROM LoanerHideMark m WHERE m.ownerId = :owner")
  List<UUID> findHiddenShipTypeIds(@Param("owner") UUID owner);

  /**
   * Lists the members who hid a loaner type.
   *
   * @param shipTypeId the loaner type
   * @return the members' ids
   */
  @Query("SELECT m.ownerId FROM LoanerHideMark m WHERE m.shipTypeId = :shipTypeId")
  List<UUID> findOwnersHiding(@Param("shipTypeId") UUID shipTypeId);

  /**
   * Gives the given members a mark on the surviving type of a ship-type merge wherever they hid the
   * merged type, with the time they hid it; a mark they already carry on the survivor stays.
   *
   * @param retiredId the ship type merged away
   * @param survivorId the ship type that stays
   * @param owners the members, not empty
   * @return how many marks were set
   */
  @Modifying(flushAutomatically = true)
  @Query(
      value =
          """
          INSERT INTO hangar_loaner_hidden (owner_id, ship_type_id, hidden_at)
          SELECT owner_id, :survivorId, hidden_at FROM hangar_loaner_hidden
          WHERE ship_type_id = :retiredId AND owner_id IN (:owners)
          ON CONFLICT (owner_id, ship_type_id) DO NOTHING
          """,
      nativeQuery = true)
  int copyToShipType(
      @Param("retiredId") UUID retiredId,
      @Param("survivorId") UUID survivorId,
      @Param("owners") Collection<UUID> owners);

  /**
   * Clears every mark on a loaner type, the last step of a ship-type merge that moved them.
   *
   * @param shipTypeId the loaner type
   * @return how many marks were cleared
   */
  @Modifying(flushAutomatically = true)
  @Query("DELETE FROM LoanerHideMark m WHERE m.shipTypeId = :shipTypeId")
  int clearShipType(@Param("shipTypeId") UUID shipTypeId);
}
