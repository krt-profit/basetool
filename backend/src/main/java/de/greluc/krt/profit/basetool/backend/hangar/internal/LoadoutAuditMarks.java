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

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLoadoutCount;
import org.jetbrains.annotations.NotNull;

/**
 * Adds the numbers of loadouts and active marks to the hangar event of a ship change that concerns
 * any (REQ-LOADOUT-045); every other event stays as it is.
 */
final class LoadoutAuditMarks {

  private LoadoutAuditMarks() {}

  /**
   * Adds the numbers to an event's details.
   *
   * @param count the numbers
   * @param details the event's details
   * @return the details with {@code loadouts}, {@code activeMarks} and {@code shares}, unchanged
   *     without a loadout
   */
  static @NotNull AuditDetails of(@NotNull ShipLoadoutCount count, @NotNull AuditDetails details) {
    return count.loadouts() == 0
        ? details
        : details
            .with("loadouts", count.loadouts())
            .with("activeMarks", count.activeMarks())
            .with("shares", count.shares());
  }
}
