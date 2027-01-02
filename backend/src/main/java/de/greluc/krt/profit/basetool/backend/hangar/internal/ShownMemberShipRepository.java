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

import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.travel.api.MemberShip;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Reads the owner's visible ships for the travel pickers (REQ-HANGAR-044). */
interface ShownMemberShipRepository extends Repository<Ship, UUID> {

  /** The projection and visibility rule shared by list and detail. */
  String SHOWN =
      """
      SELECT new de.greluc.krt.profit.basetool.backend.travel.api.MemberShip(
        s.id, s.shipType.id, s.name)
      FROM Ship s
      WHERE s.owner.id = :ownerId AND
      """
          + ShipRepository.NOT_HIDDEN_LOANER;

  /**
   * Lists the member's ships and visible loaners.
   *
   * @param ownerId the member
   * @return the ship id, type id and optional name of each entry
   */
  @Query(SHOWN)
  List<MemberShip> findByOwner(@Param("ownerId") UUID ownerId);

  /**
   * Finds one ship the member can pick for travel.
   *
   * @param shipId the ship
   * @param ownerId the member
   * @return the entry when the member owns it and has not hidden it
   */
  @Query(SHOWN + " AND s.id = :shipId")
  Optional<MemberShip> findByShipAndOwner(
      @Param("shipId") UUID shipId, @Param("ownerId") UUID ownerId);
}
