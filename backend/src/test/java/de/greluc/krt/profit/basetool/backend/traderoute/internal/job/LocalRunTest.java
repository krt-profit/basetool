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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobStatus;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobsUnavailableException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Which states of a computation are stored, and in which order (REQ-TRADE-039, REQ-TRADE-041). */
class LocalRunTest {

  private final LocalRun run =
      new LocalRun(
          RouteRun.queued(TestTasks.NEVER, 0),
          mock(JobTicket.class),
          mock(RouteWork.class),
          mock(JobLane.Place.class));
  private final List<RouteRun> stored = new ArrayList<>();

  @Test
  void aBetterResultThatCameMeanwhileIsNotReplacedByOneThatCouldNotBeStored() {
    run.improve(() -> TestTasks.result("older"));
    assertThatThrownBy(() ->
            run.publish(_ -> {
              run.improve(() -> TestTasks.result("newer"));
              throw unavailable();
            }))
        .isInstanceOf(RouteJobsUnavailableException.class);

    run.publish(stored::add);

    assertThat(stored).extracting(RouteRun::result).containsExactly(TestTasks.result("newer"));
  }

  @Test
  void aRepeatedEndStoresTheSameAndNothingComesBetween() {
    assertThatThrownBy(() ->
            run.end(
                state -> state.ended(RouteJobStatus.COMPLETED, Instant.EPOCH, null, Instant.MAX),
                _ -> {
                  throw unavailable();
                }))
        .isInstanceOf(RouteJobsUnavailableException.class);

    assertThat(run.change(state -> state.started(Instant.EPOCH), stored::add)).isFalse();
    assertThat(
            run.end(
                state -> state.ended(RouteJobStatus.ABORTED, Instant.MAX, null, Instant.MAX),
                stored::add))
        .isTrue();

    assertThat(stored).extracting(RouteRun::status).containsExactly(RouteJobStatus.COMPLETED);
    assertThat(run.isOver()).isTrue();
  }

  private static RouteJobsUnavailableException unavailable() {
    return new RouteJobsUnavailableException(new IllegalStateException("no store"));
  }
}
