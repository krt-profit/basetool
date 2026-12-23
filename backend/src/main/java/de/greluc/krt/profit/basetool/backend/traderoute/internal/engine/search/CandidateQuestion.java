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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search;

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Asks for the best terminal for one more stop (REQ-TRADE-044, block 3).
 *
 * @param stops the terminals of the route in flying order, without a round trip's return; at least
 *     one
 * @param position the position of the new stop, counted from zero
 * @param held the cargo that stays, at the landings of the longer route, or {@code null} when all
 *     of it is planned anew
 * @param soldCommodityId the commodity the new stop has to buy from the route, or {@code null}
 * @param onward whether to estimate the best flight after the new stop as well
 */
public record CandidateQuestion(
    @NotNull @Unmodifiable List<UUID> stops,
    int position,
    @Nullable HeldLots held,
    @Nullable UUID soldCommodityId,
    boolean onward) {

  /** Copies the stops. */
  public CandidateQuestion {
    stops = List.copyOf(stops);
  }
}
