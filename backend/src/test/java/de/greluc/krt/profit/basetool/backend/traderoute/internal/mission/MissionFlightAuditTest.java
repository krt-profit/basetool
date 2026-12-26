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

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRouteBoard;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteLiveSync;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightEnd;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightEvent;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

/** What the open pages of a mission hear of its flights (REQ-TRADE-144, REQ-TRADE-185). */
class MissionFlightAuditTest {

  private static final UUID MISSION = UUID.fromString("0b7f4f6e-8a51-4f0e-9d0c-6a1c2f3b4d5e");
  private static final UUID ROUTE = UUID.fromString("1c8a5a7f-9b62-4a1f-8e1d-7b2d3a4c5e6f");
  private static final UUID FLIGHT = UUID.fromString("2d9b6b80-ac73-4b20-9f2e-8c3e4b5d6f70");
  private static final UUID MEMBER = UUID.fromString("3eac7c91-bd84-4c31-a03f-9d4f5c6e7081");

  private final MissionRouteBoard missions = mock(MissionRouteBoard.class);
  private final TradeRouteLiveSync liveSync = mock(TradeRouteLiveSync.class);
  private final MissionFlightAudit audit =
      new MissionFlightAudit(
          missions, mock(AuditRecorder.class), mock(AuthHelperService.class), liveSync);

  @BeforeEach
  void nameTheMission() {
    when(missions.nameOf(MISSION)).thenReturn("Cargo run");
  }

  @Test
  void aStartIsAnnouncedToTheListOfTheRoutesAsWell() {
    audit.record(MISSION, ROUTE, FLIGHT, MEMBER, new FlightEvent.Started(2, 1));

    verify(liveSync).missionFlightStartedOrEnded(MISSION);
    verifyNoMoreInteractions(liveSync);
  }

  @ParameterizedTest
  @EnumSource(FlightEnd.class)
  void anEndIsAnnouncedToTheListOfTheRoutesAsWell(FlightEnd cause) {
    audit.record(
        MISSION,
        ROUTE,
        FLIGHT,
        MEMBER,
        new FlightEvent.Ended(cause, 1, BigDecimal.ONE, BigDecimal.TEN));

    verify(liveSync).missionFlightStartedOrEnded(MISSION);
    verifyNoMoreInteractions(liveSync);
  }

  @ParameterizedTest
  @MethodSource("changes")
  void aChangeIsAnnouncedToTheFlightAlone(FlightEvent change) {
    audit.record(MISSION, ROUTE, FLIGHT, MEMBER, change);

    verify(liveSync).missionFlightChanged(MISSION);
    verifyNoMoreInteractions(liveSync);
  }

  private static Stream<FlightEvent> changes() {
    return Stream.of(
        new FlightEvent.Stepped(0, 1),
        new FlightEvent.LoadingChanged(0, UUID.randomUUID(), TradeSide.PURCHASE, null),
        new FlightEvent.MarksChanged(List.of(), List.of()),
        new FlightEvent.Edited(RouteJobKind.REPLAN, 2),
        new FlightEvent.Undone(2),
        new FlightEvent.Redone(2));
  }
}
