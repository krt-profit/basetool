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
import de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerPlan.EndedLoaner;
import de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerRowRepository.LoanerRow;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * The loaners through the account merge and the ship-type merge (REQ-HANGAR-041): a loaner moves
 * with its location, fitted mark, unit and mission assignment, and where the merge would leave one
 * member two loaners of one type, the one that member already holds stays and the moving one goes
 * through {@link LoanerHoldings#dropDuplicates}, before the rows move, so the unique index never
 * sees both.
 */
@Component
@RequiredArgsConstructor
class LoanerMerges {

  private final LoanerLocks locks;
  private final LoanerRowRepository rows;
  private final LoanerHoldings holdings;
  private final EntityManager entityManager;

  /**
   * Takes the loaner locks of both accounts of an account merge, before the merge locks the account
   * rows, as every member-side write takes them.
   *
   * @param source the account being emptied
   * @param target the account being kept
   */
  void lockAccounts(@NotNull UUID source, @NotNull UUID target) {
    locks.forMembers(List.of(source, target));
  }

  /**
   * Drops the source's loaners of the types the target holds, before the account merge moves the
   * source's ships; the source's other loaners move with them.
   *
   * @param source the account being emptied
   * @param target the account being kept
   * @return how many of the source's loaners move and how many were dropped
   */
  @NotNull
  AccountLoaners beforeAccountMove(@NotNull UUID source, @NotNull UUID target) {
    List<LoanerRow> sourceLoaners = rows.findLoanerRows(List.of(source));
    if (sourceLoaners.isEmpty()) {
      return AccountLoaners.NONE;
    }
    Set<UUID> targetTypes =
        rows.findLoanerRows(List.of(target)).stream()
            .map(LoanerRow::shipTypeId)
            .collect(Collectors.toSet());
    List<EndedLoaner> duplicates =
        sourceLoaners.stream()
            .filter(row -> targetTypes.contains(row.shipTypeId()))
            .map(row -> new EndedLoaner(row.shipId(), source, row.shipTypeId()))
            .toList();
    drop(duplicates, LoanerTrigger.ACCOUNT_MERGE);
    return new AccountLoaners(sourceLoaners.size() - duplicates.size(), duplicates.size());
  }

  /**
   * Brings the target's loaners in line with the ships it holds after the account merge.
   *
   * @param target the account being kept
   */
  void afterAccountMove(@NotNull UUID target) {
    holdings.reconcile(List.of(target), LoanerTrigger.ACCOUNT_MERGE);
  }

  /**
   * Drops the loaners of a ship type merged away whose member already holds a loaner of the
   * survivor, before the ship-type merge moves the merged type's ships onto the survivor.
   *
   * @param ships the merged type's ships, locked
   * @param survivorId the ship type that stays
   * @return the ships left to move onto the survivor
   */
  @NotNull
  List<Ship> beforeShipTypeMove(@NotNull List<Ship> ships, @NotNull UUID survivorId) {
    List<Ship> loaners = ships.stream().filter(Ship::isLoaner).toList();
    if (loaners.isEmpty()) {
      return ships;
    }
    Set<UUID> holding =
        Set.copyOf(
            rows.findOwnersHoldingLoaner(
                survivorId, loaners.stream().map(ship -> ship.getOwner().getId()).toList()));
    List<EndedLoaner> duplicates =
        loaners.stream()
            .filter(ship -> holding.contains(ship.getOwner().getId()))
            .map(ship ->
                new EndedLoaner(ship.getId(), ship.getOwner().getId(), ship.getShipType().getId()))
            .toList();
    if (duplicates.isEmpty()) {
      return ships;
    }
    drop(duplicates, LoanerTrigger.SHIP_TYPE_MERGE);
    Set<UUID> dropped = duplicates.stream().map(EndedLoaner::shipId).collect(Collectors.toSet());
    return ships.stream().filter(ship -> !dropped.contains(ship.getId())).toList();
  }

  /**
   * Drops the duplicates and writes their deletion before the merge moves the rows that remain.
   *
   * @param duplicates the loaner rows to drop
   * @param trigger the merge
   */
  private void drop(@NotNull List<EndedLoaner> duplicates, @NotNull LoanerTrigger trigger) {
    if (duplicates.isEmpty()) {
      return;
    }
    holdings.dropDuplicates(duplicates, trigger);
    entityManager.flush();
  }

  /**
   * The source's loaners in an account merge.
   *
   * @param moved how many move to the target with the source's ships
   * @param dropped how many were dropped because the target holds one of their type
   */
  record AccountLoaners(int moved, int dropped) {

    /** The account merge of a source that holds no loaner. */
    static final AccountLoaners NONE = new AccountLoaners(0, 0);
  }
}
