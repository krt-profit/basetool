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

import de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerMerges.AccountLoaners;
import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRows;
import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRowsMover;
import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRowsReassignment;
import de.greluc.krt.profit.basetool.backend.platform.api.PreparedUserReassignmentParticipant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The hangar's part of the account merge: the ships and loaners follow the member (REQ-SEC-046,
 * REQ-HANGAR-041). It takes both accounts' loaner locks before the merge locks the account rows,
 * drops the source's loaners of the types the target holds before the ships move, and brings the
 * target's loaners in line afterwards. The merge's audit row counts the own ships under {@code
 * ship.owner_id} and the loaners moved and dropped under {@code ship.owner_id.loaners}.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class HangarUserReassignment extends OwnedRowsReassignment
    implements PreparedUserReassignmentParticipant {

  static final int POSITION = 20;

  /** The column the ships and loaners follow the member in. */
  private static final OwnedRows SHIPS = OwnedRows.of("ship", "owner_id");

  /** The audit row's label of the loaners among the moved rows of {@link #SHIPS}. */
  private static final String LOANERS = SHIPS.qualified() + ".loaners";

  private final LoanerMerges loanerMerges;

  /**
   * Declares the module's columns.
   *
   * @param mover the engine that runs the statements
   * @param loanerMerges the loaners through the merge
   */
  public HangarUserReassignment(@NotNull OwnedRowsMover mover, @NotNull LoanerMerges loanerMerges) {
    super(mover, POSITION, List.of(SHIPS), List.of());
    this.loanerMerges = loanerMerges;
  }

  @Override
  public void prepareMerge(@NotNull UUID source, @NotNull UUID target) {
    loanerMerges.lockAccounts(source, target);
  }

  /**
   * Moves the source's ships and loaners onto the target, the source's loaners of a type the target
   * holds dropped first, then reconciles the target.
   *
   * @param source the account being emptied
   * @param target the account being kept
   * @return the own ships moved, then the loaners moved and dropped, each only when not zero
   */
  @Override
  public @NotNull List<Moved> reassign(@NotNull UUID source, @NotNull UUID target) {
    AccountLoaners loaners = loanerMerges.beforeAccountMove(source, target);
    int repointed = super.reassign(source, target).stream().mapToInt(Moved::rows).sum();
    loanerMerges.afterAccountMove(target);
    List<Moved> moved = new ArrayList<>(2);
    int ships = repointed - loaners.moved();
    if (ships > 0) {
      moved.add(new Moved(SHIPS.qualified(), ships));
    }
    if (loaners.moved() > 0 || loaners.dropped() > 0) {
      moved.add(new Moved(LOANERS, loaners.moved(), loaners.dropped()));
    }
    return List.copyOf(moved);
  }
}
