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

import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.internal.LoanerMerges.AccountLoaners;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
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
 * target's loaners in line afterwards. The hide marks follow by the same rule (REQ-HANGAR-044):
 * aligned first, then moved with the marks the target already carries kept. The merge's audit row
 * counts the own ships under {@code ship.owner_id}, the loaners moved and dropped under {@code
 * ship.owner_id.loaners} and the hide marks under {@code hangar_loaner_hidden.owner_id}. Once ships
 * moved, both accounts' own hangars and the overviews of the units holding a moved ship hear it
 * after the commit (REQ-HANGAR-013).
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class HangarUserReassignment extends OwnedRowsReassignment
    implements PreparedUserReassignmentParticipant {

  static final int POSITION = 20;

  /** The column the ships and loaners follow the member in. */
  private static final OwnedRows SHIPS = OwnedRows.of("ship", "owner_id");

  /** The column the hide marks follow the member in, one mark per loaner type. */
  private static final OwnedRows HIDE_MARKS =
      OwnedRows.deduped("hangar_loaner_hidden", "owner_id", "ship_type_id");

  /** The audit row's label of the loaners among the moved rows of {@link #SHIPS}. */
  private static final String LOANERS = SHIPS.qualified() + ".loaners";

  private final LoanerMerges loanerMerges;
  private final ShipRepository shipRepository;
  private final HangarUnitLiveSync unitLiveSync;
  private final LiveSyncPublisher liveSync;

  /**
   * Declares the module's columns.
   *
   * @param mover the engine that runs the statements
   * @param loanerMerges the loaners through the merge
   * @param shipRepository reads the units of the ships that move
   * @param unitLiveSync announces the unit overviews
   * @param liveSync announces the accounts' own hangars
   */
  public HangarUserReassignment(
      @NotNull OwnedRowsMover mover,
      @NotNull LoanerMerges loanerMerges,
      @NotNull ShipRepository shipRepository,
      @NotNull HangarUnitLiveSync unitLiveSync,
      @NotNull LiveSyncPublisher liveSync) {
    super(mover, POSITION, List.of(SHIPS, HIDE_MARKS), List.of());
    this.loanerMerges = loanerMerges;
    this.shipRepository = shipRepository;
    this.unitLiveSync = unitLiveSync;
    this.liveSync = liveSync;
  }

  @Override
  public void prepareMerge(@NotNull UUID source, @NotNull UUID target) {
    loanerMerges.lockAccounts(source, target);
  }

  /**
   * Moves the source's ships, loaners and hide marks onto the target, the source's loaners of a
   * type the target holds dropped first, then reconciles the target. When ships moved, both
   * accounts' own hangars and the overviews of the units the moved ships belong to are announced
   * after the commit.
   *
   * @param source the account being emptied
   * @param target the account being kept
   * @return the own ships moved, the loaners moved and dropped, then the hide marks moved and
   *     dropped, each only when not zero
   */
  @Override
  public @NotNull List<Moved> reassign(@NotNull UUID source, @NotNull UUID target) {
    AccountLoaners loaners = loanerMerges.beforeAccountMove(source, target);
    List<UUID> movingUnits = shipRepository.findOrgUnitIdsByOwnerId(source);
    List<Moved> repointed = super.reassign(source, target);
    loanerMerges.afterAccountMove(target);
    int rows = rowsOf(repointed, SHIPS);
    if (rows > 0) {
      announce(List.of(source, target), movingUnits);
    }
    List<Moved> moved = new ArrayList<>(3);
    int ships = rows - loaners.moved();
    if (ships > 0) {
      moved.add(new Moved(SHIPS.qualified(), ships));
    }
    if (loaners.moved() > 0 || loaners.dropped() > 0) {
      moved.add(new Moved(LOANERS, loaners.moved(), loaners.dropped()));
    }
    repointed.stream()
        .filter(entry -> entry.column().equals(HIDE_MARKS.qualified()))
        .forEach(moved::add);
    return List.copyOf(moved);
  }

  /**
   * Announces the section {@code ships} after the commit to the members' own hangars, to the
   * overview of each given unit and to the all-units room.
   *
   * @param members the accounts whose hangars changed
   * @param units the units holding a moved ship
   */
  private void announce(@NotNull List<UUID> members, @NotNull List<UUID> units) {
    for (UUID member : members) {
      liveSync.publishAfterCommit(
          LiveSyncTopic.of(LiveSyncTopicClass.HANGAR_OWN, member),
          List.of(HangarUnitLiveSync.SHIPS));
    }
    unitLiveSync.unitsChanged(units);
  }

  /**
   * Reads how many rows of one declared column the mover re-pointed.
   *
   * @param repointed what the mover reported
   * @param rows the declared column
   * @return its re-pointed rows, zero when none moved
   */
  private static int rowsOf(@NotNull List<Moved> repointed, @NotNull OwnedRows rows) {
    return repointed.stream()
        .filter(entry -> entry.column().equals(rows.qualified()))
        .mapToInt(Moved::rows)
        .sum();
  }
}
