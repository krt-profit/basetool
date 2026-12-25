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

import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightOutcome;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Ends the flights nobody wrote to and deletes old history entries (REQ-TRADE-154). */
@Service
@RequiredArgsConstructor
class FlightCleanup {

  private final FlightRepository repository;
  private final EndedFlightRepository history;
  private final RunningFlights flights;
  private final FlightEnding ending;
  private final TradeRouteProperties properties;
  private final TransactionTemplate transaction;
  private final Clock clock;

  /**
   * Ends every expired flight in a transaction of its own, then deletes the old entries.
   *
   * @return how many flights ended and entries went
   */
  int run() {
    Instant now = clock.instant();
    Instant lastWrite = now.minus(properties.flight().expiry());
    long expired =
        repository.findExpired(lastWrite).stream().filter(id -> expire(id, lastWrite)).count();
    Integer deleted =
        transaction.execute(
            _ -> history.deleteEndedBefore(now.minus(properties.flight().historyRetention())));
    return (int) expired + Objects.requireNonNullElse(deleted, 0);
  }

  /** Ends a flight unless somebody wrote to it or ended it meanwhile. */
  private boolean expire(@NotNull UUID flightId, @NotNull Instant lastWrite) {
    return Boolean.TRUE.equals(
        transaction.execute(_ ->
            repository
                .lockExpired(flightId, lastWrite)
                .map(flight -> ending.end(flights.loaded(flight), FlightOutcome.EXPIRED))
                .isPresent()));
  }
}
