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
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import java.time.Instant;
import java.util.List;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A checked request for a route job.
 *
 * @param kind what it computes
 * @param stops the most stops it searches
 * @param fingerprint what it computes and on which data; equal for equal results (REQ-TRADE-040)
 * @param currentUntil when the first price of its data changes its age band
 * @param request the working request
 * @param ships what the route counts with for each of the member's ships
 * @param vanished how many avoided connections and systems there are no more; the request leaves
 *     them out
 * @param work the computation
 * @param target what its result is written to, in the words of the {@link ResultWriter}, or {@code
 *     null} when it is only shown
 * @param basedOn what counts in the route its result is compared with
 */
public record RouteTask(
    @NotNull RouteJobKind kind,
    int stops,
    @NotNull String fingerprint,
    @NotNull Instant currentUntil,
    @NotNull RouteRequest request,
    @NotNull @Unmodifiable List<RouteJobShip> ships,
    int vanished,
    @NotNull RouteWork work,
    @With @Nullable String target,
    @With @NotNull MemberHoldings basedOn) {

  /** Copies the ships. */
  public RouteTask {
    ships = List.copyOf(ships);
  }

  /**
   * Creates a request whose result is only shown.
   *
   * @param kind what it computes
   * @param stops the most stops it searches
   * @param fingerprint what it computes and on which data
   * @param currentUntil when the first price of its data changes its age band
   * @param request the working request
   * @param ships what the route counts with for each of the member's ships
   * @param vanished how many avoided connections and systems there are no more
   * @param work the computation
   */
  public RouteTask(
      @NotNull RouteJobKind kind,
      int stops,
      @NotNull String fingerprint,
      @NotNull Instant currentUntil,
      @NotNull RouteRequest request,
      @NotNull @Unmodifiable List<RouteJobShip> ships,
      int vanished,
      @NotNull RouteWork work) {
    this(
        kind,
        stops,
        fingerprint,
        currentUntil,
        request,
        ships,
        vanished,
        work,
        null,
        MemberHoldings.NONE);
  }

  /**
   * Tells which of the member's own things its answer shows figures of.
   *
   * @return what counts in it and in its base
   */
  @NotNull
  public MemberHoldings holdings() {
    return MemberHoldings.of(request, ships).and(basedOn);
  }
}
