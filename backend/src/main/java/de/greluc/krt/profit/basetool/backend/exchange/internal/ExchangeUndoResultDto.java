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

import de.greluc.krt.profit.basetool.backend.hangar.api.LeftOutPart;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotStep;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What an undo of a client's writes did (REQ-XCH-022).
 *
 * @param restored how many entries were set back to their state before the client's writes, an
 *     ended share counted as one
 * @param skipped the entries left as they are, with the reason
 * @param inactiveLoadouts the names of the restored loadouts that are not active again, because
 *     someone else moved the ship's active mark after the client deleted them, at most {@link
 *     #MAX_LISTED}
 * @param inactiveLoadoutsTotal how many loadouts that are; they count as restored
 * @param leftOut the items restored loadouts lost, at most {@link #MAX_LISTED}
 * @param leftOutTotal how many items they lost
 * @param lostLoadouts the loadouts that went with a loaner the undo ended, at most {@link
 *     #MAX_LISTED}
 * @param lostLoadoutsTotal how many loadouts went that way
 * @param endedShares how many shares of loadouts the client had started ended
 */
public record ExchangeUndoResultDto(
    int restored,
    @NotNull @Unmodifiable List<Skipped> skipped,
    @NotNull @Unmodifiable List<String> inactiveLoadouts,
    int inactiveLoadoutsTotal,
    @NotNull @Unmodifiable List<LeftOutItem> leftOut,
    int leftOutTotal,
    @NotNull @Unmodifiable List<LostLoadout> lostLoadouts,
    int lostLoadoutsTotal,
    int endedShares) {

  /** The most lost items, lost loadouts and inactive loadouts one answer lists each. */
  public static final int MAX_LISTED = 100;

  /**
   * One entry the undo left alone.
   *
   * @param resource the entry's {@link ExchangeResource}, such as {@code SHIP} or {@code LOANER}
   * @param label the entry's name — a blueprint, a material or item, a ship's or a loaner's type, a
   *     refinery order's location — or {@code null} when it is no longer known
   * @param reason {@code CHANGED_AFTERWARDS} when it was changed after the client's last write, or
   *     when it is a loadout the member shared or an unfinished mission has chosen, {@code GONE}
   *     when it no longer belongs to the member or what it names is gone, {@code
   *     ACTIVE_LOADOUT_GONE} when the loadout that was active before could not be made active again
   *     and none is active now, {@code HOLDS_OWN_LOADOUTS} when a ship the client created holds a
   *     loadout or note of the member's own, or {@code STOCK_BOOKED} when a refinery pickup booked
   *     its yield into stock
   */
  @Schema(name = "Skipped")
  public record Skipped(@NotNull String resource, @Nullable String label, @NotNull String reason) {}

  /**
   * One item a restored loadout did not get back, because the catalogue no longer holds it
   * (REQ-LOADOUT-019).
   *
   * @param loadout the loadout's name
   * @param slot the path of the slot the part was in, or {@code null} for the paint
   * @param part what the part or paint was called, or {@code null} when no name was kept
   * @param partDe its German name, or {@code null}
   * @param trail the slots from the topmost one down to the slot, which the page words; empty for
   *     the paint and for a slot the ship no longer lists
   */
  public record LeftOutItem(
      @NotNull String loadout,
      @Nullable String slot,
      @Nullable String part,
      @Nullable String partDe,
      @NotNull @Unmodifiable List<SlotStep> trail) {

    /**
     * Maps a lost item.
     *
     * @param item the item
     * @param trail the slots down to its slot
     * @return the entry
     */
    static @NotNull LeftOutItem of(@NotNull LeftOutPart item, @NotNull List<SlotStep> trail) {
      return new LeftOutItem(item.loadout(), item.slot(), item.name(), item.nameDe(), trail);
    }
  }

  /**
   * One loadout that went with a loaner the member no longer holds (REQ-LXCH-008).
   *
   * @param loadout the loadout's name
   * @param shipType the name of the loaner's type
   */
  public record LostLoadout(@NotNull String loadout, @NotNull String shipType) {}
}
