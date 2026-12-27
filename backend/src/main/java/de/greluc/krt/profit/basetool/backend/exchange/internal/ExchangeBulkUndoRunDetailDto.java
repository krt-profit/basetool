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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * A bulk undo run with the entries it left alone and the loadouts it brought back inactive
 * (REQ-XCH-034).
 *
 * @param run the run
 * @param skipped the first skipped entries, failed members first
 * @param skippedTotal how many skipped entries the run has in all
 * @param inactiveLoadouts the first restored loadouts that are not active again, because someone
 *     else moved the ship's active mark after the client deleted them (REQ-LXCH-008)
 * @param inactiveLoadoutsTotal how many of them the run has in all; they count as restored
 */
public record ExchangeBulkUndoRunDetailDto(
    ExchangeBulkUndoRunDto run,
    List<SkippedEntry> skipped,
    long skippedTotal,
    List<InactiveLoadout> inactiveLoadouts,
    long inactiveLoadoutsTotal) {

  /**
   * One entry the run left alone, or a member it could not process.
   *
   * @param memberName the member's display name
   * @param resource {@code BLUEPRINT}, {@code STOCK} or {@code SHIP}, or {@code null} for a failed
   *     member
   * @param label the entry's name as the member's pages show it, or {@code null} when unknown
   * @param reason {@code CHANGED_AFTERWARDS}, {@code GONE}, {@code ACTIVE_LOADOUT_GONE}, {@code
   *     HOLDS_OWN_LOADOUTS}, {@code STOCK_BOOKED}, {@code BUSY} or {@code FAILED}
   */
  public record SkippedEntry(
      @Nullable String memberName,
      @Nullable String resource,
      @Nullable String label,
      String reason) {}

  /**
   * One restored loadout that is not active again.
   *
   * @param memberName the member's display name
   * @param loadout the loadout's name, or {@code null} when the journal no longer holds it
   */
  public record InactiveLoadout(@Nullable String memberName, @Nullable String loadout) {}
}
