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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteAdmission;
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
import de.greluc.krt.profit.basetool.backend.traderoute.internal.AnswerPriceRanges;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.AnswerStops;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RatedAnswers;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RatingDisclosure;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.RouteEdits;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteSearches;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteOpening;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.shared.SharedRouteOpening;
import java.util.List;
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
  private final RouteEdits edits;
  private final JobRoutes routes;
  private final SavedRouteOpening savedRoutes;
  private final SharedRouteOpening sharedRoutes;
  private final RatingDisclosure disclosure;
  private final AnswerPriceRanges ranges;

  @NotNull
  @Override
  public RouteJob search(
      @NotNull UUID memberId, @NotNull RouteJobChannel channel, @NotNull RouteRequest request) {
    return shown(searches.search(request, new JobOwner(memberId, channel)));
  }

  @NotNull
  @Override
  public RouteJob openSaved(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull UUID routeId,
      @NotNull List<RouteShipEntry> ships,
      @NotNull RouteAdmission admission) {
    JobOwner owner = new JobOwner(memberId, channel);
    return shown(
        (ships.isEmpty()
                ? savedRoutes.open(owner, routeId, admission)
                : savedRoutes.openWith(owner, routeId, ships, admission))
            .job());
  }

  @NotNull
  @Override
  public RouteJob openShared(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull String code,
      @NotNull List<RouteShipEntry> ships) {
    return shown(sharedRoutes.open(new JobOwner(memberId, channel), code, ships).job());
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
    return shown(edits.replan(request, new JobOwner(memberId, channel), null));
  }

  @NotNull
  @Override
  public RouteJob optimise(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull RouteOptimiseRequest request) {
    return shown(edits.optimise(request, new JobOwner(memberId, channel), null));
  }

  @NotNull
  @Override
  public RouteJob candidates(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull RouteCandidatesRequest request) {
    return shown(edits.candidates(request, new JobOwner(memberId, channel)));
  }

  @NotNull
  @Override
  public RouteJob alternatives(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull RouteAlternativesRequest request) {
    return shown(edits.alternatives(request, new JobOwner(memberId, channel)));
  }

  @NotNull
  @Override
  public RouteJob read(
      @NotNull UUID memberId, @NotNull RouteJobChannel channel, @NotNull UUID jobId) {
    return shown(jobs.read(jobId, new JobOwner(memberId, channel)));
  }

  @NotNull
  @Override
  public RouteJob stop(
      @NotNull UUID memberId, @NotNull RouteJobChannel channel, @NotNull UUID jobId) {
    return shown(jobs.stop(jobId, new JobOwner(memberId, channel)));
  }

  @NotNull
  private RouteJob shown(@NotNull RouteJob job) {
    return ranges.in(disclosure.of(job, RatedAnswers::job), AnswerStops::job);
  }
}
