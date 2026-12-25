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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRows;
import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRowsMover;
import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRowsReassignment;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The loadouts' part of the account merge: the reports about the member and the member's own follow
 * (REQ-LOADOUT-050). Two open reports of the merged accounts on one share become one. The loadouts
 * move with their ships.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class LoadoutUserReassignment extends OwnedRowsReassignment {

  static final int POSITION = 240;

  private static final String SHARE_REPORTS = "loadout_share_report";
  private static final String VALUE_REPORTS = "loadout_value_report";

  /**
   * Declares the module's columns.
   *
   * @param mover the engine that runs the statements
   */
  public LoadoutUserReassignment(@NotNull OwnedRowsMover mover) {
    super(
        mover,
        POSITION,
        List.of(
            OwnedRows.of(SHARE_REPORTS, "owner_id"),
            OwnedRows.deduped(SHARE_REPORTS, "reporter_id", "loadout_id", "closed_at"),
            OwnedRows.of(VALUE_REPORTS, "reporter_id")),
        List.of());
  }
}
