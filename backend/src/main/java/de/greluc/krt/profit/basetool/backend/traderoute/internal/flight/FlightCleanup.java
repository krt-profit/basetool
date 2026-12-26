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

import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Ends the flights nobody wrote to, deletes old history entries and forgets the ships that left the
 * hangar (REQ-TRADE-154).
 */
@Slf4j
@Service
@RequiredArgsConstructor
class FlightCleanup {

  private final FlightRepository repository;
  private final EndedFlightRepository history;
  private final RunningFlights flights;
  private final FlightEnding ending;
  private final GoneShips goneShips;
  private final TradeRouteProperties properties;
  private final TransactionTemplate transaction;
  private final Clock clock;

  /**
   * Ends every expired flight in a transaction of its own, deletes the old entries and then forgets
   * the gone ships. A flight or a mission route that cannot be written holds up nothing else.
   *
   * @return how many flights ended, entries went and mission routes forgot a ship
   * @throws IllegalStateException when a flight or a mission route could not be written, with the
   *     reasons
   */
  int run() {
    Instant now = clock.instant();
    Instant lastWrite = now.minus(properties.flight().expiry());
    List<UUID> flightIds = repository.findExpired(lastWrite);
    List<RuntimeException> failures = new ArrayList<>();
    long expired = flightIds.stream().filter(id -> expire(id, lastWrite, failures)).count();
    Integer deleted =
        transaction.execute(
            _ -> history.deleteEndedBefore(now.minus(properties.flight().historyRetention())));
    int forgotten = goneShips.forget(failures::add);
    if (!failures.isEmpty()) {
      IllegalStateException failed =
          new IllegalStateException(
              "%d flights or mission routes could not be cleaned up".formatted(failures.size()));
      failures.forEach(failed::addSuppressed);
      throw failed;
    }
    return (int) expired + Objects.requireNonNullElse(deleted, 0) + forgotten;
  }

  private boolean expire(
      @NotNull UUID flightId,
      @NotNull Instant lastWrite,
      @NotNull List<RuntimeException> failures) {
    try {
      return expire(flightId, lastWrite);
    } catch (RuntimeException e) {
      log.warn("Flight {} could not be ended.", flightId, e);
      failures.add(e);
      return false;
    }
  }

  /** Ends a flight unless somebody wrote to it or ended it meanwhile. */
  private boolean expire(@NotNull UUID flightId, @NotNull Instant lastWrite) {
    return Boolean.TRUE.equals(
        transaction.execute(_ ->
            repository
                .lockExpired(flightId, lastWrite)
                .map(flight -> ending.end(flights.loaded(flight), FlightEnd.EXPIRED, null))
                .isPresent()));
  }
}
