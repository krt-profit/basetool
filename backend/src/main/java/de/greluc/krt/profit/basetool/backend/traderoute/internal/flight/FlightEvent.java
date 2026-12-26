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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flight;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlownTrade;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** What happened to a flight, as the audit of a mission flight names it (REQ-TRADE-173). */
public sealed interface FlightEvent {

  /**
   * It started.
   *
   * @param stops how many stops it has
   * @param ships how many ships fly it
   */
  record Started(int stops, int ships) implements FlightEvent {}

  /**
   * The convoy moved.
   *
   * @param from the step before
   * @param to the step now
   */
  record Stepped(int from, int to) implements FlightEvent {}

  /**
   * A loading job was ticked, changed or unticked.
   *
   * @param stop the position of its stop
   * @param commodityId its commodity
   * @param side whether it is bought or sold
   * @param actual what was traded, or {@code null} after an untick
   */
  record LoadingChanged(
      int stop,
      @NotNull UUID commodityId,
      @NotNull TradeSide side,
      FlownTrade.@Nullable Actual actual)
      implements FlightEvent {}

  /**
   * The marks changed.
   *
   * @param set the new ones
   * @param cleared the ones that are gone
   */
  record MarksChanged(
      @NotNull @Unmodifiable List<Mark> set, @NotNull @Unmodifiable List<Mark> cleared)
      implements FlightEvent {

    /** Copies the lists. */
    public MarksChanged {
      set = List.copyOf(set);
      cleared = List.copyOf(cleared);
    }

    /**
     * One mark.
     *
     * @param stop the first stop at its terminal, or {@code null} once the route has none
     * @param commodityId its commodity
     * @param side sold out for a purchase, no demand for a sale
     * @param remainingScu how much is left
     */
    public record Mark(
        @Nullable Integer stop,
        @NotNull UUID commodityId,
        @NotNull TradeSide side,
        int remainingScu) {}
  }

  /**
   * An edit replaced the rest of the route.
   *
   * @param block the building block that computed it, or {@code null} for the ships' present values
   * @param stops how many stops the route has now
   */
  record Edited(@Nullable RouteJobKind block, int stops) implements FlightEvent {}

  /**
   * An edit was undone.
   *
   * @param stops how many stops the route has now
   */
  record Undone(int stops) implements FlightEvent {}

  /**
   * An undone edit was applied again.
   *
   * @param stops how many stops the route has now
   */
  record Redone(int stops) implements FlightEvent {}

  /**
   * It ended.
   *
   * @param cause why
   * @param stopReached the stop it was at or left last, counted from one
   * @param earned the margin of the ticked sales
   * @param planned the profit planned at the start
   */
  record Ended(
      @NotNull FlightEnd cause,
      int stopReached,
      @NotNull BigDecimal earned,
      @NotNull BigDecimal planned)
      implements FlightEvent {}
}
