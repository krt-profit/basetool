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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobsUnavailableException;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

/** What a repeated round over the computations logs, and whom a failure stops. */
class RunRoundsTest {

  private static final Logger LOGGER = (Logger) LoggerFactory.getLogger(RunRounds.class);

  private final ListAppender<ILoggingEvent> logged = new ListAppender<>();
  private final RunRounds rounds = new RunRounds("lease renewal");
  private final List<LocalRun> runs = List.of(run(), run());

  @BeforeEach
  void listen() {
    logged.start();
    LOGGER.addAppender(logged);
  }

  @AfterEach
  void stopListening() {
    LOGGER.detachAppender(logged);
  }

  @Test
  void anUnreachableStoreIsLoggedOnceAndItsReturnOnce() {
    for (int round = 0; round < 3; round++) {
      rounds.round(runs, _ -> unavailable());
    }
    assertThat(logged.list).extracting(ILoggingEvent::getLevel).containsExactly(Level.WARN);

    rounds.round(runs, _ -> {});
    rounds.round(runs, _ -> {});
    assertThat(logged.list)
        .extracting(ILoggingEvent::getLevel)
        .containsExactly(Level.WARN, Level.INFO);

    rounds.round(runs, _ -> unavailable());
    assertThat(logged.list).hasSize(3);
  }

  @Test
  void anUnreachableStoreEndsTheRoundAndAnotherFailureDoesNot() {
    AtomicInteger asked = new AtomicInteger();

    rounds.round(
        runs,
        _ -> {
          asked.incrementAndGet();
          unavailable();
        });
    assertThat(asked).hasValue(1);

    rounds.round(
        runs,
        _ -> {
          asked.incrementAndGet();
          throw new IllegalStateException("one computation only");
        });
    assertThat(asked).hasValue(3);
  }

  @Test
  void anErrorOfOneComputationReachesNeitherTheOthersNorTheSchedule() {
    AtomicInteger asked = new AtomicInteger();

    rounds.round(
        runs,
        _ -> {
          asked.incrementAndGet();
          throw new StackOverflowError("on purpose");
        });

    assertThat(asked).hasValue(2);
    assertThat(logged.list).hasSize(1);
  }

  private static void unavailable() {
    throw new RouteJobsUnavailableException(new IllegalStateException("no store"));
  }

  private static LocalRun run() {
    return new LocalRun(
        RouteRun.queued(TestTasks.NEVER, 0),
        mock(JobTicket.class),
        mock(RouteWork.class),
        mock(JobLane.Place.class));
  }
}
