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

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightOutcome;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteSettings;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** One flight that cannot be ended holds up nothing else (REQ-TRADE-154). */
class FlightCleanupTest {

  private static final UUID BROKEN = new UUID(1, 1);
  private static final UUID SOUND = new UUID(1, 2);

  private final FlightRepository repository = mock(FlightRepository.class);
  private final EndedFlightRepository history = mock(EndedFlightRepository.class);
  private final RunningFlights flights = mock(RunningFlights.class);
  private final FlightEnding ending = mock(FlightEnding.class);
  private final FlightCleanup cleanup =
      new FlightCleanup(
          repository,
          history,
          flights,
          ending,
          TradeRouteSettings.withDeadline(Duration.ofMinutes(1)),
          new TransactionTemplate(mock(PlatformTransactionManager.class)),
          Clock.systemUTC());

  @Test
  void theOthersEndAndTheOldEntriesGo_andTheRunCountsAsFailed() {
    Flight sound = mock(Flight.class);
    LoadedFlight loaded = mock(LoadedFlight.class);
    IllegalStateException broken = new IllegalStateException("cannot be read");
    when(repository.findExpired(any())).thenReturn(List.of(BROKEN, SOUND));
    when(repository.lockExpired(eq(BROKEN), any())).thenThrow(broken);
    when(repository.lockExpired(eq(SOUND), any())).thenReturn(Optional.of(sound));
    when(flights.loaded(sound)).thenReturn(loaded);
    when(ending.end(any(), any())).thenReturn(new UUID(2, 1));

    assertThatThrownBy(cleanup::run)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("1 of 2")
        .hasSuppressedException(broken);

    verify(ending).end(loaded, FlightOutcome.EXPIRED);
    verify(history).deleteEndedBefore(any());
  }
}
