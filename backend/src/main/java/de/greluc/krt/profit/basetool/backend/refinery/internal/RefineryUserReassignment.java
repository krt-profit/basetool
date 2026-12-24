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

package de.greluc.krt.profit.basetool.backend.refinery.internal;

import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRows;
import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRowsMover;
import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRowsReassignment;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** The refinery's part of the account merge: the refinery orders follow the member. */
@Component
public class RefineryUserReassignment extends OwnedRowsReassignment {

  static final int POSITION = 30;

  private final RefineryQueueLiveSync liveSync;

  /**
   * Declares the module's columns.
   *
   * @param mover the engine that runs the statements
   * @param liveSync announces the moved rows
   */
  public RefineryUserReassignment(
      @NotNull OwnedRowsMover mover, @NotNull RefineryQueueLiveSync liveSync) {
    super(mover, POSITION, List.of(OwnedRows.of("refinery_order", "owner_id")), List.of());
    this.liveSync = liveSync;
  }

  /**
   * Moves the source's refinery orders onto the target and announces them after the commit.
   *
   * @param source the account being emptied
   * @param target the account being kept
   * @return what moved, empty when nothing did
   */
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull List<Moved> reassign(@NotNull UUID source, @NotNull UUID target) {
    List<Moved> moved = super.reassign(source, target);
    if (!moved.isEmpty()) {
      liveSync.ordersChanged();
    }
    return moved;
  }
}
