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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.datajob;

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeDataJob;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeDataJobReader;
import de.greluc.krt.profit.basetool.backend.platform.api.ScheduledJob;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.JobSchedule;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import java.time.Clock;
import java.util.List;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;

/** Lists every job behind the route tool's data: the catalogue's and the tool's own. */
@Service
@RequiredArgsConstructor
public class RouteDataJobs {

  private static final String SUCCESS = "SUCCESS";
  private static final String FAILED = "FAILED";

  private final TradeDataJobReader catalogue;
  private final DataJobRunRepository runs;
  private final TradeRouteProperties properties;
  private final Clock clock;

  /**
   * Lists the jobs with their last run.
   *
   * @return the catalogue's jobs, then the tool's own
   */
  @NotNull
  @Unmodifiable
  public List<TradeDataJob> list() {
    Stream<TradeDataJob> own =
        Stream.of(
            own(ScheduledJob.STOP_RATING_CLEANUP, properties.ratings().cleanupSchedule()),
            own(ScheduledJob.TRADEROUTE_FLIGHT_CLEANUP, properties.flight().cleanupSchedule()));
    return Stream.concat(catalogue.jobs().stream(), own).toList();
  }

  @NotNull
  private TradeDataJob own(@NotNull ScheduledJob job, @NotNull JobSchedule schedule) {
    long interval = schedule.interval(clock.instant()).toSeconds();
    return runs.findById(job.label())
        .map(run ->
            new TradeDataJob(
                job.label(),
                interval,
                schedule.isOn(),
                run.getStartedAt(),
                run.getFinishedAt(),
                run.isFailed() ? FAILED : SUCCESS,
                run.getItems()))
        .orElseGet(
            () -> new TradeDataJob(job.label(), interval, schedule.isOn(), null, null, null, 0));
  }
}
