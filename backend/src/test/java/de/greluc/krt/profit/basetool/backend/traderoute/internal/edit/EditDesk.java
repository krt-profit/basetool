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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.edit;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteAlternativesRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCandidatesRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCargoMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteEdit;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteEditStop;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobStatus;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteOptimiseRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteReplanRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteTakenTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteComputation;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteDescriber;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteWorld;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobBudget;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobTicket;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteTask;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteWork;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.json.JsonMapper;

/** Runs the edits of one member in a hand-made world at once, each job readable by the next. */
final class EditDesk {

  static final JobOwner OWNER = new JobOwner(UUID.randomUUID(), RouteJobChannel.WEB);

  private final Map<UUID, RouteJob> readable = new HashMap<>();
  private final List<RouteTask> tasks = new ArrayList<>();
  private final FlightResultWriter writer;
  private final RouteEdits edits;
  private boolean stopping;

  EditDesk(RouteWorld world) {
    this(world, new FlightOnDesk());
  }

  EditDesk(RouteWorld world, FlightRoutes flights) {
    this(world, flights, BoundProperties.defaults(TradeRouteProperties.class));
  }

  EditDesk(RouteWorld world, TradeRouteProperties properties) {
    this(world, new FlightOnDesk(), properties);
  }

  private EditDesk(RouteWorld world, FlightRoutes flights, TradeRouteProperties properties) {
    RouteJobs jobs = mock(RouteJobs.class);
    when(jobs.read(any(), any())).thenAnswer(call -> read(call.getArgument(0)));
    when(jobs.start(any(), any())).thenAnswer(call -> run(call.getArgument(0)));
    RouteDescriber describer = new RouteDescriber(world);
    RouteDiffer differ = new RouteDiffer(world);
    writer = new FlightResultWriter(flights, JsonMapper.builder().build());
    edits =
        new RouteEdits(
            mock(JobBudget.class),
            new EditPreparation(
                new JobRoutes(jobs), flights, world.resolver(properties), properties),
            new RouteEditComputation(
                new RouteComputation(properties),
                describer,
                differ,
                new StopChoices(
                    describer, differ, world, Clock.fixed(RouteWorld.NOW, ZoneOffset.UTC))),
            writer,
            jobs);
  }

  private RouteJob read(UUID id) {
    if (!readable.containsKey(id)) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTE_JOB_EXPIRED, "error.traderoute.jobs.expired");
    }
    return readable.get(id);
  }

  private RouteJob run(RouteTask task) {
    tasks.add(task);
    UUID id = UUID.randomUUID();
    RouteWork.Outcome outcome = task.work().run(_ -> {}, () -> stopping);
    JobTicket ticket =
        new JobTicket(
            id,
            OWNER,
            task.kind(),
            task.stops(),
            RouteWorld.NOW,
            UUID.randomUUID(),
            task.fingerprint(),
            task.request(),
            task.ships(),
            task.vanished(),
            task.target(),
            task.basedOn(),
            false);
    TradeRouteResult answered = writer.write(ticket, outcome.result(), () -> true).orElseThrow();
    RouteJob job =
        new RouteJob(
            id,
            task.kind(),
            outcome.complete() ? RouteJobStatus.COMPLETED : RouteJobStatus.DEADLINE,
            RouteWorld.NOW,
            RouteWorld.NOW,
            RouteWorld.NOW,
            60,
            task.request(),
            task.ships(),
            task.vanished(),
            0,
            0,
            answered,
            task.holdings(),
            task.target() != null);
    readable.put(job.id(), job);
    return job;
  }

  /** Searches around some stops of a stored route with another request. */
  RouteJob optimise(RouteRequest request, TradeRoute stored, String... pinned) {
    return edits.optimise(
        request,
        stored,
        Stream.of(pinned).map(RouteWorld::id).collect(Collectors.toSet()),
        OWNER,
        Map.of());
  }

  /** Lets every later job find itself stopped. */
  void stopFromNowOn() {
    stopping = true;
  }

  /** Lets every job so far expire. */
  void expireAll() {
    readable.clear();
  }

  /** Names what the last job computed. */
  String lastFingerprint() {
    return tasks.getLast().fingerprint();
  }

  /** Plans the cargo of stops without a base. */
  RouteJob plan(RouteRequest request, String... stops) {
    return replan(new RouteEdit(null, request, stops(stops), null, null), RouteCargoMode.REPLAN);
  }

  /** Plans the cargo anew on other stops. */
  RouteJob replan(RouteJob base, String... stops) {
    return replan(onto(base, stops), RouteCargoMode.REPLAN);
  }

  /** Keeps the cargo on other stops. */
  RouteJob keep(RouteJob base, String... stops) {
    return replan(onto(base, stops), RouteCargoMode.KEEP);
  }

  /** Holds the earlier cargo on a longer route. */
  RouteJob hold(RouteJob base, String... stops) {
    return replan(onto(base, stops), RouteCargoMode.HOLD);
  }

  RouteJob replan(RouteEdit edit, RouteCargoMode mode) {
    return edits.replan(new RouteReplanRequest(edit, mode, null), OWNER, null);
  }

  /** Adds alternatives to the cargo. */
  RouteJob take(RouteJob base, RouteTakenTrade... taken) {
    return take(onto(base), taken);
  }

  /** Adds alternatives to the cargo of an edit's route. */
  RouteJob take(RouteEdit edit, RouteTakenTrade... taken) {
    return edits.replan(
        new RouteReplanRequest(edit, RouteCargoMode.ADD, List.of(taken)), OWNER, null);
  }

  /** Searches better stops around the pinned ones. */
  RouteJob optimise(RouteEdit edit) {
    return edits.optimise(new RouteOptimiseRequest(edit), OWNER, null);
  }

  /** Finds terminals for a further stop. */
  RouteJob candidates(RouteEdit edit, int position, boolean hold, @Nullable String sold) {
    return edits.candidates(
        new RouteCandidatesRequest(edit, position, hold, sold == null ? null : RouteWorld.id(sold)),
        OWNER);
  }

  /** Finds more cargo for a stop. */
  RouteJob alternatives(RouteEdit edit, int stop) {
    return edits.alternatives(new RouteAlternativesRequest(edit, stop), OWNER);
  }

  /** Edits a job's route, with its stops unless others are named. */
  static RouteEdit onto(RouteJob base, String... stops) {
    return new RouteEdit(
        new RouteBase(base.id(), 0), null, stops.length == 0 ? null : stops(stops), null, null);
  }

  static List<RouteEditStop> stops(String... names) {
    return Stream.of(names).map(name -> new RouteEditStop(RouteWorld.id(name), null)).toList();
  }

  /** Reads the only route of a job. */
  static TradeRoute routeOf(RouteJob job) {
    return Objects.requireNonNull(job.result()).routes().getFirst();
  }
}
