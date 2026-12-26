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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.edit;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCargoMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteMark;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteTakenTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteFigures;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.PlannedTrade;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Everything an edit's result depends on beside the engine's query (REQ-TRADE-040).
 *
 * @param stops the stops of the route
 * @param marks what the member found sold out or unwanted
 * @param removed the terminals the member took off the route
 * @param mode what happens to the cargo planned so far
 * @param planned the cargo so far, which stays or is compared with
 * @param before the figures of the route with that cargo, or {@code null} without a base
 * @param taken the alternatives to add
 * @param position the position of the further stop or of the stop to load at, or {@code null}
 * @param soldCommodityId the commodity a further stop has to buy, or {@code null}
 * @param onward whether the best flight after a further stop is estimated
 * @param asked what the request says about the stops
 */
public record EditInputs(
    @NotNull @Unmodifiable List<EditedStop> stops,
    @NotNull @Unmodifiable List<RouteMark> marks,
    @NotNull @Unmodifiable Set<UUID> removed,
    @NotNull RouteCargoMode mode,
    @NotNull @Unmodifiable List<PlannedTrade> planned,
    @Nullable TradeRouteFigures before,
    @NotNull @Unmodifiable List<RouteTakenTrade> taken,
    @Nullable Integer position,
    @Nullable UUID soldCommodityId,
    boolean onward,
    @NotNull AskedStops asked) {

  /** Copies the lists. */
  public EditInputs {
    stops = List.copyOf(stops);
    marks = List.copyOf(marks);
    removed = Set.copyOf(removed);
    planned = List.copyOf(planned);
    taken = List.copyOf(taken);
  }

  /** Returns the terminals of the route. */
  @NotNull
  @Unmodifiable
  List<UUID> terminalIds() {
    return stops.stream().map(EditedStop::terminalId).toList();
  }

  /**
   * What the working request says about the stops; an edited route may break it.
   *
   * @param maxStops the most stops, or {@code null} for a fresh form's
   * @param startTerminalId the first stop, or {@code null}
   * @param endTerminalId the last stop, or {@code null}
   * @param forcedTerminalIds the forced terminals
   * @param excludedTerminalIds the excluded terminals
   */
  public record AskedStops(
      @Nullable Integer maxStops,
      @Nullable UUID startTerminalId,
      @Nullable UUID endTerminalId,
      @NotNull @Unmodifiable Set<UUID> forcedTerminalIds,
      @NotNull @Unmodifiable Set<UUID> excludedTerminalIds) {

    /** Copies the sets. */
    public AskedStops {
      forcedTerminalIds = Set.copyOf(forcedTerminalIds);
      excludedTerminalIds = Set.copyOf(excludedTerminalIds);
    }

    @NotNull
    static AskedStops of(@NotNull RouteRequest request) {
      return new AskedStops(
          request.maxStops(),
          request.startTerminalId(),
          request.endTerminalId(),
          request.forcedTerminalIds(),
          request.excludedTerminalIds());
    }
  }
}
