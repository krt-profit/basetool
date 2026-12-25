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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopViolation;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.TerminalRules;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.Underway;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** Finds what the stops of a route break of its request (REQ-TRADE-024, REQ-TRADE-062). */
final class StopViolations {

  private final RouteRequest request;
  private final Map<UUID, RouteTerminal> terminals;
  private final Set<UUID> avoided;
  private final TerminalRules rules;

  /**
   * Reads the rules.
   *
   * @param request the checked request
   */
  StopViolations(@NotNull ResolvedRequest request) {
    this.request = request.request();
    this.terminals = request.snapshot().terminals();
    this.avoided = request.data().geometry().avoidedTerminals(request.travel().avoided());
    this.rules =
        new TerminalRules(
            this.request.places(), this.request.offers(), request.snapshot().ratings());
  }

  /**
   * Judges the stops of a route.
   *
   * @param stops the terminals in flying order, without a round trip's return
   * @return what each of them breaks, in the same order
   */
  @NotNull
  @Unmodifiable
  List<Set<StopViolation>> of(@NotNull List<UUID> stops) {
    return IntStream.range(0, stops.size())
        .mapToObj(position -> brokenAt(position, stops))
        .toList();
  }

  @NotNull
  private Set<StopViolation> brokenAt(int position, @NotNull List<UUID> stops) {
    UUID terminal = stops.get(position);
    if (terminal.equals(Underway.ABOARD)) {
      return Set.of();
    }
    Set<StopViolation> broken =
        rules.brokenBy(Objects.requireNonNull(terminals.get(terminal), "a stop is a terminal"));
    if (request.excludedTerminalIds().contains(terminal)) {
      broken.add(StopViolation.EXCLUDED);
    }
    if (avoided.contains(terminal)) {
      broken.add(StopViolation.AVOIDED);
    }
    if (position == 0 && isOther(terminal, request.startTerminalId())) {
      broken.add(StopViolation.START);
    }
    if (position == stops.size() - 1 && isOther(terminal, request.endTerminalId())) {
      broken.add(StopViolation.END);
    }
    if (request.maxStops() != null && position >= request.maxStops()) {
      broken.add(StopViolation.STOP_COUNT);
    }
    return broken;
  }

  private static boolean isOther(@NotNull UUID terminal, @Nullable UUID asked) {
    return asked != null && !asked.equals(terminal);
  }
}
