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

package de.greluc.krt.profit.basetool.backend.reputation.internal;

import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRows;
import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRowsMover;
import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRowsReassignment;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The reputation module's part of the account merge (REQ-SEC-045): the standings follow the member,
 * and a scope both accounts hold keeps the kept account's standing; the kept account's sharing
 * choice stays (REQ-REP-008). A merge that moved standings is announced to the unit reputation
 * overviews (REQ-REP-007).
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class MemberReputationUserReassignment extends OwnedRowsReassignment {

  static final int POSITION = 45;

  private final ReputationUnitLiveSync unitLiveSync;

  /**
   * Declares the module's columns.
   *
   * @param mover the engine that runs the statements
   * @param unitLiveSync announces the unit reputation overviews
   */
  public MemberReputationUserReassignment(
      @NotNull OwnedRowsMover mover, @NotNull ReputationUnitLiveSync unitLiveSync) {
    super(
        mover,
        POSITION,
        List.of(
            OwnedRows.deduped("member_reputation", "user_id", "faction_reputation_id", "scope_id")),
        List.of("member_reputation_sharing.user_id"));
    this.unitLiveSync = unitLiveSync;
  }

  /**
   * Moves the source's standings onto the target and, when any moved or was dropped, announces the
   * unit reputation overviews after the commit (REQ-REP-007).
   *
   * @param source the account being emptied
   * @param target the account being kept
   * @return what the mover re-pointed and dropped
   */
  @Override
  public @NotNull List<Moved> reassign(@NotNull UUID source, @NotNull UUID target) {
    List<Moved> moved = super.reassign(source, target);
    if (moved.stream().anyMatch(entry -> entry.rows() > 0 || entry.dropped() > 0)) {
      unitLiveSync.standingsChanged();
    }
    return moved;
  }
}
