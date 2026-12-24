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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RoutePlanning;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteSearches;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.validation.annotation.Validated;

/** Starts, reads and stops route jobs of any channel through the services the web uses. */
@Service
@Validated
@RequiredArgsConstructor
class ChannelRoutePlanning implements RoutePlanning {

  private final RouteSearches searches;
  private final RouteJobs jobs;

  @NotNull
  @Override
  public RouteJob search(
      @NotNull UUID memberId, @NotNull RouteJobChannel channel, @NotNull RouteRequest request) {
    return searches.search(request, new JobOwner(memberId, channel));
  }

  @NotNull
  @Override
  public RouteJob read(
      @NotNull UUID memberId, @NotNull RouteJobChannel channel, @NotNull UUID jobId) {
    return jobs.read(jobId, new JobOwner(memberId, channel));
  }

  @NotNull
  @Override
  public RouteJob stop(
      @NotNull UUID memberId, @NotNull RouteJobChannel channel, @NotNull UUID jobId) {
    return jobs.stop(jobId, new JobOwner(memberId, channel));
  }
}
