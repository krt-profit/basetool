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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteAlternativesRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCandidatesRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteOptimiseRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RoutePlanning;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteReplanRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.RouteEdits;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteSearches;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteOpening;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.shared.SharedRouteOpening;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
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
  private final RouteEdits edits;
  private final JobRoutes routes;
  private final SavedRouteOpening savedRoutes;
  private final SharedRouteOpening sharedRoutes;

  @NotNull
  @Override
  public RouteJob search(
      @NotNull UUID memberId, @NotNull RouteJobChannel channel, @NotNull RouteRequest request) {
    return searches.search(request, new JobOwner(memberId, channel));
  }

  @NotNull
  @Override
  public RouteJob openSaved(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull UUID routeId,
      @NotNull List<RouteShipEntry> ships,
      @NotNull Consumer<RouteJob> admission) {
    JobOwner owner = new JobOwner(memberId, channel);
    Consumer<RouteJob> stopping = job -> admit(job, owner, admission);
    return (ships.isEmpty()
            ? savedRoutes.open(owner, routeId, stopping)
            : savedRoutes.openWith(owner, routeId, ships, stopping))
        .job();
  }

  private void admit(
      @NotNull RouteJob job, @NotNull JobOwner owner, @NotNull Consumer<RouteJob> admission) {
    try {
      admission.accept(job);
    } catch (RuntimeException refused) {
      giveUp(job, owner, refused);
      throw refused;
    }
  }

  /** Stops a refused job; that it cannot be stopped does not hide the refusal. */
  private void giveUp(
      @NotNull RouteJob job, @NotNull JobOwner owner, @NotNull RuntimeException refused) {
    try {
      jobs.stop(job.id(), owner);
    } catch (RuntimeException e) {
      refused.addSuppressed(e);
    }
  }

  @NotNull
  @Override
  public RouteJob openShared(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull String code,
      @NotNull List<RouteShipEntry> ships) {
    return sharedRoutes.open(new JobOwner(memberId, channel), code, ships).job();
  }

  @NotNull
  @Override
  public RouteRequest requestOf(
      @NotNull UUID memberId, @NotNull RouteJobChannel channel, @NotNull RouteBase base) {
    return routes.read(base, new JobOwner(memberId, channel)).request();
  }

  @NotNull
  @Override
  public RouteJob replan(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull RouteReplanRequest request) {
    return edits.replan(request, new JobOwner(memberId, channel));
  }

  @NotNull
  @Override
  public RouteJob optimise(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull RouteOptimiseRequest request) {
    return edits.optimise(request, new JobOwner(memberId, channel));
  }

  @NotNull
  @Override
  public RouteJob candidates(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull RouteCandidatesRequest request) {
    return edits.candidates(request, new JobOwner(memberId, channel));
  }

  @NotNull
  @Override
  public RouteJob alternatives(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull RouteAlternativesRequest request) {
    return edits.alternatives(request, new JobOwner(memberId, channel));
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
