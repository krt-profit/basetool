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

package de.greluc.krt.profit.basetool.backend.hangar.api;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Locks entries of one member's hangar, own ships and loaners alike, and lists its loaners. */
public interface HeldShipRepository extends Repository<Ship, UUID> {

  /**
   * Locks some entries of a member's hangar in ascending id order, so that two writers over
   * overlapping selections queue instead of deadlocking (REQ-LXCH-006); another member's is neither
   * returned nor locked.
   *
   * @param ids the entries' ids
   * @param owner the member
   * @return those the member holds, locked for this transaction, ordered by id
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT s FROM Ship s WHERE s.id IN :ids AND s.owner.id = :owner ORDER BY s.id")
  List<Ship> lockAllHeldByOrderById(@Param("ids") Collection<UUID> ids, @Param("owner") UUID owner);

  /**
   * Lists a member's loaners, hidden ones included.
   *
   * @param owner the member
   * @return the loaners
   */
  @Query(
      "SELECT new de.greluc.krt.profit.basetool.backend.hangar.api.HeldLoaner(s.id,"
          + " s.shipType.name) FROM Ship s WHERE s.owner.id = :owner AND"
          + ShipRepository.IS_LOANER)
  List<HeldLoaner> findLoanersOf(@Param("owner") UUID owner);
}
