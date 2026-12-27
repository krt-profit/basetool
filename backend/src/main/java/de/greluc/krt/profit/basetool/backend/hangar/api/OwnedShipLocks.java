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
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * The locks {@link ShipRepository} takes on members' ships without loading one. Each query locks in
 * ascending id order and returns the ids it locked.
 */
public interface OwnedShipLocks {

  /**
   * Locks every ship of the given owners, loaners included: for a write that can end or change any
   * loaner of theirs, and for one that changes the ships by SQL, such as an account deletion or
   * merge, which must hold no ship of the member as a managed entity.
   *
   * @param owners the owners' user ids
   * @return the ids of the locked ships
   */
  @Query(
      value = "SELECT id FROM ship WHERE owner_id IN (:owners) ORDER BY id FOR UPDATE",
      nativeQuery = true)
  List<UUID> lockIdsOwnedBy(@Param("owners") Collection<UUID> owners);

  /**
   * Locks ships whoever owns them, for a write that changes several of them by SQL one after the
   * other.
   *
   * @param ids the ships, at least one
   * @return the ids of the locked ships
   */
  @Query(
      value = "SELECT id FROM ship WHERE id IN (:ids) ORDER BY id FOR NO KEY UPDATE",
      nativeQuery = true)
  List<UUID> lockIds(@Param("ids") Collection<UUID> ids);

  /**
   * Locks a member's loaners among the named rows, for a batch that names them in any order; an own
   * ship and another member's loaner stay unlocked.
   *
   * @param owner the member's user id
   * @param ids the named ids, at least one
   * @return the ids of the locked loaners
   */
  @Query(
      value =
          "SELECT id FROM ship WHERE owner_id = :owner AND id IN (:ids)"
              + " AND origin = 'LOANER' ORDER BY id FOR NO KEY UPDATE",
      nativeQuery = true)
  List<UUID> lockNamedLoaners(@Param("owner") UUID owner, @Param("ids") Collection<UUID> ids);

  /**
   * Locks every ship of the given ship types, whoever owns it, before a transaction merges types
   * one after the other; each merge then reads its ships as the merges before it left them.
   *
   * @param shipTypeIds the ship types, at least one
   * @return the ids of the locked ships
   */
  @Query(
      value =
          "SELECT id FROM ship WHERE ship_type_id IN (:shipTypeIds)"
              + " ORDER BY id FOR NO KEY UPDATE",
      nativeQuery = true)
  List<UUID> lockIdsOfTypes(@Param("shipTypeIds") Collection<UUID> shipTypeIds);

  /**
   * Locks the fitted ships {@link ShipRepository#resetAllFittedScoped} is about to clear.
   *
   * @param isAdminAllScope {@code true} iff the caller is admin without an active selection
   * @param activeOrgUnitId pinned OrgUnit id, or {@code null}
   * @param memberOrgUnitIds the union of OrgUnits the caller belongs to (non-admin path)
   * @param lockedOwners the owners whose ships from before {@code lockedBefore} are left out
   * @param lockedBefore the open phase's live time, or {@code null} when nothing is locked
   * @return the ids of the locked ships
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      "SELECT s.id FROM Ship s WHERE"
          + ShipRepository.FITTED_FOR_RESET
          + ShipScope.TRIPLE
          + ShipRelocationScope.UNLOCKED
          + " ORDER BY s.id")
  List<UUID> lockFittedScoped(
      @Param("isAdminAllScope") boolean isAdminAllScope,
      @Param("activeOrgUnitId") @Nullable UUID activeOrgUnitId,
      @Param("memberOrgUnitIds") Collection<UUID> memberOrgUnitIds,
      @Param("lockedOwners") Collection<UUID> lockedOwners,
      @Param("lockedBefore") @Nullable Instant lockedBefore);
}
