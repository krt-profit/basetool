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

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.traderoute.CommittedTradeMarket;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightDevice;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightLoadingJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightSourceKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightStartRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightStepRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightTickRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCargoMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteEdit;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteEditStop;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteReplanRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.RouteEdits;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.RouteJobs;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.ApplicationContext;

/** A committed member who flies a ship of 100 SCU over a committed market. */
final class FlightWorld {

  final CommittedTradeMarket market;
  final HangarFixtures hangar;
  final JobOwner owner;
  final FlightWriter writer;
  final UUID hauler;

  private final RouteEdits edits;
  private final RouteJobs jobs;
  private final FlightStarting starting;
  private final FlightProgress progress;
  private final FlightEnding ending;

  FlightWorld(@NotNull ApplicationContext context, @NotNull CommittedRows committed) {
    market = new CommittedTradeMarket(context, committed);
    hangar =
        HangarFixtures.of(context).withTag("Flight" + UUID.randomUUID()).withCommitted(committed);
    owner = new JobOwner(hangar.member("one").getId(), RouteJobChannel.WEB);
    writer = FlightWriter.of(owner);
    hauler = CommittedTradeMarket.hauler(context, committed, 100);
    edits = context.getBean(RouteEdits.class);
    jobs = context.getBean(RouteJobs.class);
    starting = context.getBean(FlightStarting.class);
    progress = context.getBean(FlightProgress.class);
    ending = context.getBean(FlightEnding.class);
  }

  @NotNull
  UUID member() {
    return owner.memberId();
  }

  /** Asks for one hauler with some starting capital. */
  @NotNull
  RouteRequest request(@Nullable Long capital) {
    return request(capital, 0);
  }

  /** Asks for one hauler with the given capital and safety margin in percent. */
  @NotNull
  RouteRequest request(@Nullable Long capital, int margin) {
    return requestOf(new RouteShipEntry(hauler, 1, null, null, 0, capital, null, null), margin);
  }

  @NotNull
  static RouteRequest requestOf(@NotNull RouteShipEntry ship) {
    return requestOf(ship, 0);
  }

  @NotNull
  private static RouteRequest requestOf(@NotNull RouteShipEntry ship, int margin) {
    return new RouteRequest(
        List.of(ship),
        null,
        false,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        margin);
  }

  /** Plans the cargo of some terminals. */
  @NotNull
  RouteJob planned(@NotNull RouteRequest request, @NotNull UUID... terminals) {
    return ended(new RouteEdit(null, request, stops(terminals), null, null));
  }

  /** Runs an edit to its end. */
  @NotNull
  RouteJob ended(@NotNull RouteEdit edit) {
    return ended(edit, null, null);
  }

  /** Runs an edit started on some device to its end. */
  @NotNull
  private RouteJob ended(
      @NotNull RouteEdit edit, @Nullable RouteCargoMode mode, @Nullable FlightDevice device) {
    UUID job = edits.replan(new RouteReplanRequest(edit, mode, null), owner, device).id();
    return await()
        .pollInSameThread()
        .until(() -> jobs.read(job, owner), read -> read.status().isEnded());
  }

  /** Flies some terminals with one hauler. */
  @NotNull
  MemberFlight flying(@NotNull UUID... terminals) {
    return flying(request(null), terminals);
  }

  @NotNull
  MemberFlight flying(@NotNull RouteRequest request, @NotNull UUID... terminals) {
    return flying(planned(request, terminals));
  }

  /** Flies the route of an ended job. */
  @NotNull
  MemberFlight flying(@NotNull RouteJob job) {
    return launch(UUID.randomUUID(), job.id(), null);
  }

  /** Flies the route of an ended job by a request with some start id. */
  @NotNull
  MemberFlight launch(@NotNull UUID startId, @NotNull UUID job, @Nullable UUID replaced) {
    return starting.start(
        writer,
        new FlightStartRequest(
            startId, job, 0, FlightSourceKind.COMPUTED, null, null, replaced, null));
  }

  /** Cuts the plan of a job to other stops, outside any flight. */
  @NotNull
  RouteJob cut(@NotNull RouteJob planned, @NotNull UUID... terminals) {
    return ended(
        new RouteEdit(new RouteBase(planned.id(), 0), null, stops(terminals), null, null),
        RouteCargoMode.KEEP,
        null);
  }

  /** Edits the flight's stops as an edit job does. */
  @NotNull
  RouteJob edited(@NotNull MemberFlight seen, @NotNull UUID... terminals) {
    return edited(seen, null, terminals);
  }

  @NotNull
  RouteJob edited(
      @NotNull MemberFlight seen, @Nullable FlightDevice device, @NotNull UUID... terminals) {
    return ended(new RouteEdit(baseOf(seen), null, stops(terminals), null, null), null, device);
  }

  /** Edits the flight's stops and cuts its plan to them. */
  @NotNull
  RouteJob cut(@NotNull MemberFlight seen, @NotNull UUID... terminals) {
    return ended(
        new RouteEdit(baseOf(seen), null, stops(terminals), null, null), RouteCargoMode.KEEP, null);
  }

  @NotNull
  static RouteBase baseOf(@NotNull MemberFlight seen) {
    return new RouteBase(null, null, seen.id(), seen.routeCounter());
  }

  @NotNull
  static List<RouteEditStop> stops(@NotNull UUID... terminals) {
    return Arrays.stream(terminals).map(terminal -> new RouteEditStop(terminal, null)).toList();
  }

  /** Moves the convoy on by some steps. */
  @NotNull
  MemberFlight on(@NotNull MemberFlight flight, int steps) {
    MemberFlight now = flight;
    for (int taken = 0; taken < steps; taken++) {
      now =
          progress.step(
              writer,
              flight.id(),
              new FlightStepRequest(now.step(), now.step() + 1, now.stepCounter()));
    }
    return now;
  }

  /** Turns the convoy back to the stop it left last. */
  @NotNull
  MemberFlight back(@NotNull MemberFlight flight) {
    return progress.step(
        writer,
        flight.id(),
        new FlightStepRequest(flight.step(), flight.step() - 1, flight.stepCounter()));
  }

  @NotNull
  static FlightLoadingJob job(
      @NotNull MemberFlight flight, int stop, @NotNull UUID commodity, @NotNull TradeSide side) {
    return flight.loadingJobs().stream()
        .filter(job -> job.stop() == stop)
        .filter(job -> job.commodityId().equals(commodity) && job.side() == side)
        .findFirst()
        .orElseThrow(() -> new AssertionError(flight.loadingJobs().toString()));
  }

  /** Ticks a job as planned. */
  @NotNull
  MemberFlight tick(@NotNull MemberFlight flight, @NotNull FlightLoadingJob job) {
    return tick(flight, job, null, null);
  }

  @NotNull
  MemberFlight tick(
      @NotNull MemberFlight flight,
      @NotNull FlightLoadingJob job,
      @Nullable Integer scu,
      @Nullable String price) {
    return progress.tick(
        writer,
        flight.id(),
        job.id(),
        new FlightTickRequest(
            true, scu, price == null ? null : new BigDecimal(price), job.version()));
  }

  @NotNull
  MemberFlight untick(@NotNull MemberFlight flight, @NotNull FlightLoadingJob job) {
    return progress.tick(
        writer, flight.id(), job.id(), new FlightTickRequest(false, null, null, job.version()));
  }

  /** Gives the flight up. */
  @NotNull
  UUID abandon(@NotNull MemberFlight flight) {
    return ending.abandon(owner, flight.id(), flight.routeCounter());
  }

  /** Lists the terminals of the flight's route. */
  @NotNull
  static List<UUID> terminals(@NotNull MemberFlight flight) {
    assertThat(flight.route().stops()).isNotEmpty();
    return flight.route().stops().stream().map(stop -> stop.terminalId()).toList();
  }
}
