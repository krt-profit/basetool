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

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A route job as its member sees it (REQ-TRADE-039).
 *
 * @param id the job's id
 * @param kind what it computes
 * @param status where it stands
 * @param createdAt when the member asked for it
 * @param startedAt when the computation began, or {@code null} while it waits
 * @param endedAt when it ended, or {@code null} before
 * @param deadlineSeconds how long the computation may take
 * @param request the working request, with what an edit changed in it (REQ-TRADE-063)
 * @param ships the member's ships, in the order of the result's ships
 * @param vanished how many avoided connections and systems there are no more; the request leaves
 *     them out
 * @param ahead how many computations run or wait before it, 0 once it began
 * @param improvements how many better results it published while it ran
 * @param result what it found, the best so far while it runs; {@code null} before the first find
 * @param holdings which of the member's own things its figures come from; it stays in the backend
 * @param ofFlight whether it changed the route of a flight, so that its result holds what was
 *     really bought; it stays in the backend
 */
public record RouteJob(
    @NotNull UUID id,
    @NotNull RouteJobKind kind,
    @NotNull RouteJobStatus status,
    @NotNull Instant createdAt,
    @Nullable Instant startedAt,
    @Nullable Instant endedAt,
    long deadlineSeconds,
    @NotNull RouteRequest request,
    @NotNull @Unmodifiable List<RouteJobShip> ships,
    int vanished,
    int ahead,
    int improvements,
    @With @Nullable TradeRouteResult result,
    @JsonIgnore @Schema(hidden = true) @NotNull MemberHoldings holdings,
    @JsonIgnore @Schema(hidden = true) boolean ofFlight) {

  /** Copies the ships; the result tells no more about them than they do. */
  public RouteJob {
    ships = List.copyOf(ships);
    result = result == null ? null : result.toldWith(ships);
  }
}
