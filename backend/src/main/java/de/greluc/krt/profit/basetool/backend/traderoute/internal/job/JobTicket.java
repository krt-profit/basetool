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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.job;

import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberHoldings;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A member's handle on a computation. Everything that tells whose job it is stands here and never
 * in the computation, which members share (REQ-TRADE-040).
 *
 * @param id the job's id
 * @param owner who asked for it
 * @param kind what it computes
 * @param stops the most stops it plans, so that every replica tells a short job from a long one
 * @param createdAt when it was asked for
 * @param runId the computation it was started with
 * @param fingerprint the effective input it was asked with
 * @param request the working request
 * @param ships what the route counts with for each of the member's ships
 * @param vanished how many avoided connections and systems there are no more; the request leaves
 *     them out
 * @param target what its result is written to, in the words of the {@link ResultWriter}, or {@code
 *     null} when it is only shown
 * @param basedOn what counts in the route its result is compared with
 * @param joined whether a computation that another job started serves it
 */
public record JobTicket(
    @NotNull UUID id,
    @NotNull JobOwner owner,
    @NotNull RouteJobKind kind,
    int stops,
    @NotNull Instant createdAt,
    @NotNull UUID runId,
    @NotNull String fingerprint,
    @NotNull RouteRequest request,
    @NotNull @Unmodifiable List<RouteJobShip> ships,
    int vanished,
    @Nullable String target,
    @NotNull MemberHoldings basedOn,
    boolean joined) {

  /** Copies the ships. */
  public JobTicket {
    ships = List.copyOf(ships);
  }

  /**
   * Shows the job to its member.
   *
   * @param run the computation
   * @param deadline how long a computation may take
   * @return the job
   */
  @NotNull
  RouteJob with(@NotNull RouteRun run, @NotNull Duration deadline) {
    return new RouteJob(
        id,
        kind,
        run.status(),
        createdAt,
        run.startedAt(),
        run.endedAt(),
        deadline.toSeconds(),
        request,
        ships,
        vanished,
        run.ahead(),
        run.improvements(),
        run.result(),
        MemberHoldings.of(request, ships).and(basedOn),
        target != null);
  }
}
