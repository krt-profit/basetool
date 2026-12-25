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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.channel;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.RouteEdits;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteSearches;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteOpened;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteOpening;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.shared.SharedRouteOpening;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A channel that refuses the job of a saved route leaves no job running (REQ-TXCH-014). */
class ChannelRoutePlanningTest {

  private static final JobOwner OWNER =
      new JobOwner(new UUID(1, 1), new RouteJobChannel("a-client"));
  private static final UUID ROUTE = new UUID(2, 1);
  private static final UUID JOB = new UUID(3, 1);

  private final SavedRouteOpening opening = mock(SavedRouteOpening.class);
  private final RouteJobs jobs = mock(RouteJobs.class);
  private final ChannelRoutePlanning planning =
      new ChannelRoutePlanning(
          mock(RouteSearches.class),
          jobs,
          mock(RouteEdits.class),
          mock(JobRoutes.class),
          opening,
          mock(SharedRouteOpening.class));

  private final IllegalStateException refusal = new IllegalStateException("not for this client");

  @BeforeEach
  void openAJob() {
    RouteJob job = mock(RouteJob.class);
    when(job.id()).thenReturn(JOB);
    when(opening.open(eq(OWNER), eq(ROUTE), any()))
        .thenAnswer(call -> {
          call.<Consumer<RouteJob>>getArgument(2).accept(job);
          return mock(SavedRouteOpened.class);
        });
  }

  @Test
  void aRefusedJobIsStopped() {
    assertThatThrownBy(this::openAndRefuse).isSameAs(refusal);

    verify(jobs).stop(JOB, OWNER);
  }

  @Test
  void aJobThatCannotBeStoppedDoesNotHideTheRefusal() {
    IllegalStateException unstoppable = new IllegalStateException("the store is away");
    when(jobs.stop(JOB, OWNER)).thenThrow(unstoppable);

    assertThatThrownBy(this::openAndRefuse).isSameAs(refusal).hasSuppressedException(unstoppable);
  }

  private void openAndRefuse() {
    planning.openSaved(
        OWNER.memberId(),
        OWNER.channel(),
        ROUTE,
        List.of(),
        _ -> {
          throw refusal;
        });
  }
}
