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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.mission;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.MissionAuditEventType;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRouteBoard;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteDescriber;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteLiveSync;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightEnd;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightEvent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlownTrade;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Records every change of a mission flight in its mission's audit log and tells the mission's open
 * pages (REQ-TRADE-144, REQ-TRADE-173).
 */
@Component
@RequiredArgsConstructor
class MissionFlightAudit {

  private static final String FLIGHT = "flight";
  private static final String STOP = "stop";
  private static final String STOPS = "stops";
  private static final String COMMODITY = "commodity";
  private static final String SIDE = "side";

  /** What the audit calls the present values of the ships, which no building block computes. */
  private static final String SHIPS = "SHIPS";

  private final MissionRouteBoard missions;
  private final AuditRecorder recorder;
  private final AuthHelperService callers;
  private final TradeRouteLiveSync liveSync;

  /**
   * Records one change in the caller's transaction.
   *
   * @param missionId the mission
   * @param routeId the mission route
   * @param flightId the flight
   * @param memberId who did it, or {@code null} for whoever acts at present
   * @param event what happened
   */
  void record(
      @NotNull UUID missionId,
      @NotNull UUID routeId,
      @NotNull UUID flightId,
      @Nullable UUID memberId,
      @NotNull FlightEvent event) {
    Log log = new Log(missionId, missions.nameOf(missionId), memberId);
    AuditDetails flight = AuditDetails.of(FLIGHT, flightId);
    switch (event) {
      case FlightEvent.Started(int stops, int ships) ->
          write(
              log,
              MissionAuditEventType.MISSION_FLIGHT_STARTED,
              flight.with("route", routeId).with(STOPS, stops).with("ships", ships));
      case FlightEvent.Stepped(int from, int to) ->
          write(
              log,
              MissionAuditEventType.MISSION_FLIGHT_POSITION_STEPPED,
              flight.with("from", from).with("to", to));
      case FlightEvent.LoadingChanged loading ->
          write(
              log,
              MissionAuditEventType.MISSION_FLIGHT_LOADING_JOB_CHANGED,
              detailsOf(flight, loading));
      case FlightEvent.MarksChanged marks -> {
        marks
            .set()
            .forEach(mark ->
                write(
                    log,
                    MissionAuditEventType.MISSION_FLIGHT_MARK_SET,
                    detailsOf(flightId, mark).with("remaining", mark.remainingScu())));
        marks
            .cleared()
            .forEach(mark ->
                write(
                    log,
                    MissionAuditEventType.MISSION_FLIGHT_MARK_CLEARED,
                    detailsOf(flightId, mark)));
      }
      case FlightEvent.Edited edited ->
          write(
              log,
              MissionAuditEventType.MISSION_FLIGHT_EDIT_APPLIED,
              flight
                  .with("block", edited.block() == null ? SHIPS : edited.block())
                  .with(STOPS, edited.stops()));
      case FlightEvent.Undone(int stops) ->
          write(log, MissionAuditEventType.MISSION_FLIGHT_EDIT_UNDONE, flight.with(STOPS, stops));
      case FlightEvent.Redone(int stops) ->
          write(log, MissionAuditEventType.MISSION_FLIGHT_EDIT_REDONE, flight.with(STOPS, stops));
      case FlightEvent.Ended ended -> end(log, flight, ended);
    }
    if (event instanceof FlightEvent.Started || event instanceof FlightEvent.Ended) {
      liveSync.missionFlightStartedOrEnded(missionId);
    } else {
      liveSync.missionFlightChanged(missionId);
    }
  }

  private void end(
      @NotNull Log log, @NotNull AuditDetails flight, @NotNull FlightEvent.Ended ended) {
    AuditDetails details =
        flight
            .with("outcome", ended.cause())
            .with(STOP, ended.stopReached())
            .with("earned", ended.earned())
            .with("planned", ended.planned());
    if (ended.cause() == FlightEnd.EXPIRED) {
      callers.runAsSystem(() -> write(log, MissionAuditEventType.MISSION_FLIGHT_ENDED, details));
    } else {
      write(log, MissionAuditEventType.MISSION_FLIGHT_ENDED, details);
    }
  }

  @NotNull
  private static AuditDetails detailsOf(
      @NotNull AuditDetails flight, FlightEvent.@NotNull LoadingChanged loading) {
    AuditDetails details =
        flight
            .with(STOP, loading.stop())
            .with(COMMODITY, loading.commodityId())
            .with(SIDE, loading.side());
    FlownTrade.Actual actual = loading.actual();
    return actual == null
        ? details.with("ticked", false)
        : details
            .with("ticked", true)
            .with("scu", actual.scu())
            .with("price", RouteDescriber.money(actual.price()));
  }

  @NotNull
  private static AuditDetails detailsOf(
      @NotNull UUID flightId, FlightEvent.MarksChanged.@NotNull Mark mark) {
    return AuditDetails.of(FLIGHT, flightId)
        .with(STOP, mark.stop())
        .with(COMMODITY, mark.commodityId())
        .with(SIDE, mark.side());
  }

  private void write(
      @NotNull Log log, @NotNull MissionAuditEventType type, @NotNull AuditDetails details) {
    if (log.memberId() == null) {
      recorder.record(type, log.missionId(), log.name(), null, details);
    } else {
      recorder.recordFor(log.memberId(), type, log.missionId(), log.name(), details);
    }
  }

  private record Log(@NotNull UUID missionId, @NotNull String name, @Nullable UUID memberId) {}
}
