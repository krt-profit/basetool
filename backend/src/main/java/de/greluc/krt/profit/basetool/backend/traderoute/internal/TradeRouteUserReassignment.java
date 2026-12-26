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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRows;
import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRowsMover;
import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRowsReassignment;
import de.greluc.krt.profit.basetool.backend.platform.api.PreparedUserReassignmentParticipant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The trade-route module's part of the account merge: the saved routes, the shared routes, the
 * entries in unit lists and the stop reports follow the member, of two reports on one object and
 * day only one; the stop overheads stay with the source account, so the surviving account keeps its
 * own (REQ-SEC-046).
 */
@Component
class TradeRouteUserReassignment extends OwnedRowsReassignment
    implements PreparedUserReassignmentParticipant {

  private static final int POSITION = 240;

  private final MemberRouteLocks locks;

  /**
   * Declares the module's columns.
   *
   * @param mover the engine that runs the statements
   * @param locks locks the routes of both accounts before the merge locks the accounts
   */
  TradeRouteUserReassignment(@NotNull OwnedRowsMover mover, @NotNull MemberRouteLocks locks) {
    super(
        mover,
        POSITION,
        List.of(
            OwnedRows.of("trade_route_saved", "user_id"),
            OwnedRows.of("trade_route_shared", "user_id"),
            OwnedRows.of("trade_route_unit", "contributor_id"),
            OwnedRows.deduped("trade_route_stop_rating", "user_id", "rated_object", "report_day")),
        List.of("trade_route_stop_overheads.user_id"));
    this.locks = locks;
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void prepareMerge(@NotNull UUID source, @NotNull UUID target) {
    locks.lock(List.of(source, target));
  }
}
