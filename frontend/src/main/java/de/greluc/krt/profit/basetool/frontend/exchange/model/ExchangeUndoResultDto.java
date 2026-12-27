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

package de.greluc.krt.profit.basetool.frontend.exchange.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotStep;
import java.util.List;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What an undo of a client's writes did, as the backend reports it (REQ-XCH-022).
 *
 * @param restored how many entries were set back
 * @param skipped the entries left as they are, with the reason
 * @param inactiveLoadouts the names of the restored loadouts that are not active again, cut to a
 *     bounded list (REQ-LXCH-008)
 * @param inactiveLoadoutsTotal how many loadouts that are
 * @param leftOut the items restored loadouts lost, cut to a bounded list (REQ-LOADOUT-019)
 * @param leftOutTotal how many items they lost
 * @param lostLoadouts the loadouts that went with a loaner the undo ended, cut to a bounded list
 *     (REQ-LXCH-008)
 * @param lostLoadoutsTotal how many loadouts went that way
 * @param endedShares how many of the restored entries are shares that ended
 */
@DtoMirror
public record ExchangeUndoResultDto(
    int restored,
    @NotNull List<Skipped> skipped,
    @NotNull List<String> inactiveLoadouts,
    int inactiveLoadoutsTotal,
    @With @NotNull List<LeftOutItem> leftOut,
    int leftOutTotal,
    @NotNull List<LostLoadout> lostLoadouts,
    int lostLoadoutsTotal,
    int endedShares) {

  /**
   * One entry the undo left alone.
   *
   * @param resource {@code BLUEPRINT}, {@code STOCK} or {@code SHIP}
   * @param label the entry's name, or {@code null} when it is no longer known
   * @param reason {@code CHANGED_AFTERWARDS}, {@code GONE}, {@code ACTIVE_LOADOUT_GONE}, {@code
   *     HOLDS_OWN_LOADOUTS} or {@code STOCK_BOOKED}
   */
  public record Skipped(@NotNull String resource, @Nullable String label, @NotNull String reason) {}

  /**
   * One item a restored loadout did not get back.
   *
   * @param loadout the loadout's name
   * @param slot the path of the slot the part was in, or {@code null} for the paint
   * @param part what the part or paint was called, or {@code null} when no name was kept
   * @param partDe its German name, or {@code null}
   * @param trail the slots from the topmost one down to the slot; empty for the paint and for a
   *     slot the ship no longer lists
   */
  public record LeftOutItem(
      @NotNull String loadout,
      @Nullable String slot,
      @Nullable String part,
      @Nullable String partDe,
      @NotNull List<SlotStep> trail) {}

  /**
   * One loadout that went with a loaner the member no longer holds.
   *
   * @param loadout the loadout's name
   * @param shipType the name of the loaner's type
   */
  public record LostLoadout(@NotNull String loadout, @NotNull String shipType) {}
}
