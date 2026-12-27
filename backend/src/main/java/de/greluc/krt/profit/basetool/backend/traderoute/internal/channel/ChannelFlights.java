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

import de.greluc.krt.profit.basetool.backend.traderoute.api.EndedFlightView;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightHistoryDetail;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightMarksRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightSourceKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightStartRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightStepRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightTickRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightView;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlights;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.AnswerPriceRanges;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.AnswerStops;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RatedAnswers;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RatingDisclosure;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightChanges;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightEnding;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightHistory;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightProgress;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightStarting;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightWriter;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.validation.annotation.Validated;

/** Serves the members' flights to other modules through the services the web uses. */
@Service
@Validated
@RequiredArgsConstructor
class ChannelFlights implements MemberFlights {

  private final FlightStarting starting;
  private final FlightProgress progress;
  private final FlightChanges changes;
  private final FlightEnding ending;
  private final FlightHistory history;
  private final CountingLoadouts loadouts;
  private final RatingDisclosure disclosure;
  private final AnswerPriceRanges ranges;

  @NotNull
  @Override
  public FlightView read(@NotNull UUID memberId) {
    return view(changes.show(memberId), memberId);
  }

  @NotNull
  @Override
  public FlightView lock(@NotNull UUID memberId) {
    return held(changes.lock(memberId), memberId);
  }

  @NotNull
  @Override
  public Optional<FlightView> landed(@NotNull UUID memberId, @NotNull UUID startId) {
    return starting.landed(memberId, startId).map(flight -> view(flight, memberId));
  }

  @NotNull
  @Override
  public FlightView start(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull UUID startId,
      @NotNull UUID jobId,
      int routeIndex) {
    return view(
        starting.start(
            FlightWriter.of(new JobOwner(memberId, channel)),
            new FlightStartRequest(
                startId, jobId, routeIndex, FlightSourceKind.COMPUTED, null, null, null, null)),
        memberId);
  }

  @NotNull
  @Override
  public FlightView step(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull UUID flightId,
      @NotNull FlightStepRequest step) {
    return view(
        progress.step(FlightWriter.of(new JobOwner(memberId, channel)), flightId, step), memberId);
  }

  @NotNull
  @Override
  public FlightView tick(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull UUID flightId,
      @NotNull UUID loadingId,
      @NotNull FlightTickRequest tick) {
    return view(
        progress.tick(FlightWriter.of(new JobOwner(memberId, channel)), flightId, loadingId, tick),
        memberId);
  }

  @NotNull
  @Override
  public FlightView mark(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull UUID flightId,
      @NotNull FlightMarksRequest marks) {
    return view(
        changes.mark(FlightWriter.of(new JobOwner(memberId, channel)), flightId, marks), memberId);
  }

  @NotNull
  @Override
  public FlightView undo(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull UUID flightId,
      long routeCounter) {
    return view(
        changes.undo(FlightWriter.of(new JobOwner(memberId, channel)), flightId, routeCounter),
        memberId);
  }

  @NotNull
  @Override
  public FlightView redo(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull UUID flightId,
      long routeCounter) {
    return view(
        changes.redo(FlightWriter.of(new JobOwner(memberId, channel)), flightId, routeCounter),
        memberId);
  }

  @NotNull
  @Override
  public UUID finish(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull UUID flightId,
      long routeCounter) {
    return ending.finish(new JobOwner(memberId, channel), flightId, routeCounter);
  }

  @NotNull
  @Override
  public UUID abandon(
      @NotNull UUID memberId,
      @NotNull RouteJobChannel channel,
      @NotNull UUID flightId,
      long routeCounter) {
    return ending.abandon(new JobOwner(memberId, channel), flightId, routeCounter);
  }

  @NotNull
  @Override
  @Unmodifiable
  public List<EndedFlightView> history(@NotNull UUID memberId) {
    List<FlightHistoryDetail> ended = shown(history.details(memberId));
    Predicate<RouteContent> counting =
        loadouts.in(ended.stream().map(ChannelFlights::contentOf).toList(), memberId);
    return ended.stream()
        .map(flight -> new EndedFlightView(flight, counting.test(contentOf(flight))))
        .toList();
  }

  @NotNull
  @Override
  public EndedFlightView ended(@NotNull UUID memberId, @NotNull UUID entryId) {
    FlightHistoryDetail flight = shown(List.of(history.show(memberId, entryId))).getFirst();
    return new EndedFlightView(flight, isCounting(contentOf(flight), memberId));
  }

  @Override
  public void deleteEnded(@NotNull UUID memberId, @NotNull UUID entryId) {
    history.delete(memberId, entryId);
  }

  @NotNull
  private FlightView view(@NotNull MemberFlight flight, @NotNull UUID memberId) {
    FlightView held = held(flight, memberId);
    return new FlightView(
        ranges.in(
            held.flight(),
            (whole, change) -> whole.withRoute(AnswerStops.route(whole.route(), change))),
        held.loadoutCounting());
  }

  @NotNull
  private FlightView held(@NotNull MemberFlight flight, @NotNull UUID memberId) {
    RouteContent content =
        new RouteContent(flight.request(), flight.ships(), flight.route(), flight.dataVersion());
    return new FlightView(
        disclosure.of(
            flight, (whole, cut) -> whole.withRoute(RatedAnswers.route(whole.route(), cut))),
        isCounting(content, memberId));
  }

  @NotNull
  private List<FlightHistoryDetail> shown(@NotNull List<FlightHistoryDetail> ended) {
    return disclosure.of(
        ended,
        (flights, cut) ->
            flights.stream()
                .map(flight -> flight.withRoute(RatedAnswers.route(flight.route(), cut)))
                .toList());
  }

  private boolean isCounting(@NotNull RouteContent content, @NotNull UUID memberId) {
    return loadouts.in(List.of(content), memberId).test(content);
  }

  @NotNull
  private static RouteContent contentOf(@NotNull FlightHistoryDetail flight) {
    return new RouteContent(flight.request(), flight.ships(), flight.route(), flight.dataVersion());
  }
}
