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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine;

import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Decides which terminals can be stops (REQ-TRADE-023, REQ-TRADE-024): an exclusion beats
 * everything, a terminal the member named beats the place filters.
 */
public final class TerminalAdmission {

  private final TerminalRules rules;
  private final Set<UUID> excluded;
  private final Set<UUID> named;

  /**
   * Reads the settings of a request.
   *
   * @param query the request
   * @param ratings the aggregates its thresholds are compared with
   */
  public TerminalAdmission(@NotNull RouteQuery query, @NotNull RouteRatings ratings) {
    rules = new TerminalRules(query.places(), query.offers(), ratings);
    excluded = query.excludedTerminalIds();
    named = query.namedTerminalIds();
  }

  /**
   * Judges one terminal.
   *
   * @param terminal the terminal
   * @return whether it can be a stop; marked when it is named but fails a place filter or a rating
   *     threshold
   */
  @NotNull
  public Admission judge(@NotNull RouteTerminal terminal) {
    if (excluded.contains(terminal.id())) {
      return Admission.REFUSED;
    }
    return Admission.of(rules.brokenBy(terminal).isEmpty(), named.contains(terminal.id()));
  }
}
