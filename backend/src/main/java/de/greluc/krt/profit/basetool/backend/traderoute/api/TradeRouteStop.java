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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One stop of a route.
 *
 * @param terminalId the terminal
 * @param terminalName its name
 * @param placeId the starmap object of its place, or {@code null} when none is linked
 * @param placeName the name of its place, or {@code null} when nothing states one
 * @param bodyName the planet or moon it belongs to, or {@code null} when nothing states one
 * @param bodyId the starmap object of that planet or moon, or {@code null} when none the member may
 *     see is known (REQ-TRADE-190)
 * @param starSystemName its star system, or {@code null} when nothing states one
 * @param locationKind the kind of its place
 * @param danger how the members rate the danger of its place, or {@code null} with too few reports
 * @param bugs how the members rate its bugs, or {@code null} with too few reports
 * @param violations what it breaks of the request (REQ-TRADE-062)
 * @param pinned whether it keeps its position when the rest is optimised (REQ-TRADE-058)
 * @param inserted whether an edit brought it into the route (REQ-TRADE-053)
 * @param trades the sales, then the purchases
 * @param overheadSeconds arrival and departure
 * @param surchargeSeconds what further ships that load or unload add
 * @param loadingSeconds how long the slowest ship loads and unloads
 * @param estimates why the loading time is an estimate, empty when it is none
 * @param loadingModes the ways the ships load and unload here, each the fastest allowed one
 * @param autoLoadFee the aUEC the terminal asks for loading and unloading on its own, no part of
 *     the profit; {@code null} without such a job
 * @param loadingAdvice what to check about boxes and docks before flying
 */
public record TradeRouteStop(
    @NotNull UUID terminalId,
    @NotNull String terminalName,
    @Nullable UUID placeId,
    @Nullable String placeName,
    @Nullable String bodyName,
    @Nullable UUID bodyId,
    @Nullable String starSystemName,
    @NotNull LocationKind locationKind,
    @With @Nullable RatingAggregate danger,
    @With @Nullable RatingAggregate bugs,
    @With @NotNull @Unmodifiable Set<StopViolation> violations,
    @With boolean pinned,
    @With boolean inserted,
    @With @NotNull @Unmodifiable List<TradeRouteTrade> trades,
    @With double overheadSeconds,
    @With double surchargeSeconds,
    @With double loadingSeconds,
    @NotNull @Unmodifiable Set<StopEstimate> estimates,
    @NotNull @Unmodifiable Set<LoadingMode> loadingModes,
    @Nullable Long autoLoadFee,
    @With @NotNull @Unmodifiable List<TradeLoadingAdvice> loadingAdvice) {

  /** Copies the collections. */
  public TradeRouteStop {
    violations = Set.copyOf(violations);
    trades = List.copyOf(trades);
    estimates = Set.copyOf(estimates);
    loadingModes = Set.copyOf(loadingModes);
    loadingAdvice = loadingAdvice == null ? List.of() : List.copyOf(loadingAdvice);
  }
}
