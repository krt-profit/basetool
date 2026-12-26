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
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCodes;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The loadouts' part of the account merge: the reports about the member and the member's own follow
 * (REQ-LOADOUT-050). Two open reports of the merged accounts on one share become one. The loadouts
 * move with their ships. The administrators' open page hears when reports move, and the sharing
 * ban, which moves after this participant ran.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class LoadoutUserReassignment extends OwnedRowsReassignment {

  static final int POSITION = 240;

  private static final String SHARE_REPORTS = "loadout_share_report";
  private static final String VALUE_REPORTS = "loadout_value_report";

  private final ShareCodes shareCodes;
  private final LoadoutLiveSync liveSync;

  /**
   * Declares the module's columns.
   *
   * @param mover the engine that runs the statements
   * @param shareCodes tells whether the emptied account is banned from sharing
   * @param liveSync announces what the merge moves
   */
  LoadoutUserReassignment(
      @NotNull OwnedRowsMover mover,
      @NotNull ShareCodes shareCodes,
      @NotNull LoadoutLiveSync liveSync) {
    super(
        mover,
        POSITION,
        List.of(
            OwnedRows.of(SHARE_REPORTS, "owner_id"),
            OwnedRows.deduped(SHARE_REPORTS, "reporter_id", "loadout_id", "closed_at"),
            OwnedRows.of(VALUE_REPORTS, "reporter_id")),
        List.of());
    this.shareCodes = shareCodes;
    this.liveSync = liveSync;
  }

  @Override
  public @NotNull List<Moved> reassign(@NotNull UUID source, @NotNull UUID target) {
    List<Moved> moved = super.reassign(source, target);
    if (!moved.isEmpty()) {
      liveSync.reportsChanged();
    }
    if (shareCodes.isBanned(source)) {
      liveSync.loadoutsChanged(target);
      liveSync.bansChanged();
    }
    return moved;
  }
}
