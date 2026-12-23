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

import de.greluc.krt.profit.basetool.backend.travel.api.RouteAvoidances;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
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
 * @param vanished what the request avoids and nobody knows any more, so that it has no effect
 * @param result what it found, the best so far while it runs; {@code null} before the first find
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
    @NotNull RouteAvoidances vanished,
    @Nullable TradeRouteResult result) {

  /** Copies the ships. */
  public RouteJob {
    ships = List.copyOf(ships);
  }
}
