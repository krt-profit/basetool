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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncFanout;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The route tool's rooms get frames only while its switch is on (REQ-TRADE-183, REQ-TRADE-186). */
class TradeRouteLiveSyncTest {

  private static final UUID MEMBER = UUID.fromString("5c1e7a2b-3d4f-4a6b-8c9d-0e1f2a3b4c5d");

  private final LiveSyncPublisher publisher = mock(LiveSyncPublisher.class);
  private final TradeRouteSwitch tool = mock(TradeRouteSwitch.class);
  private final TradeRouteLiveSync liveSync = new TradeRouteLiveSync(publisher, tool);

  @Test
  void aNewDataVersionIsAnnouncedToEveryone() {
    when(tool.isEnabled()).thenReturn(true);

    liveSync.dataVersionBuilt();

    verify(publisher)
        .publish(LiveSyncTopic.global(LiveSyncTopicClass.TRADE_ROUTES_DATA), List.of("data"));
  }

  @Test
  void aMembersChangedOverheadsAreAnnouncedInTheirOwnRoom() {
    when(tool.isEnabled()).thenReturn(true);

    liveSync.overheadsChanged(MEMBER);

    verify(publisher)
        .publishAfterCommit(
            LiveSyncTopic.of(LiveSyncTopicClass.TRADE_ROUTES_OWN, MEMBER), List.of("overheads"));
  }

  @Test
  void aMembersChangedSavedRoutesAreAnnouncedInTheirOwnRoom() {
    when(tool.isEnabled()).thenReturn(true);

    liveSync.savedChanged(MEMBER);

    verify(publisher)
        .publishAfterCommit(
            LiveSyncTopic.of(LiveSyncTopicClass.TRADE_ROUTES_OWN, MEMBER), List.of("saved"));
  }

  @Test
  void aFlipOfTheSwitchReachesTheAdminPageAlsoWhileTheToolIsOff() {
    when(tool.isEnabled()).thenReturn(false);

    liveSync.switchChanged();

    verify(publisher)
        .publishAfterCommit(
            LiveSyncTopic.global(LiveSyncTopicClass.TRADE_ROUTES_ADMIN), List.of("switch"));
  }

  @Test
  void aMembersFlightAndItsHistoryAreAnnouncedInTheirOwnRoom() {
    when(tool.isEnabled()).thenReturn(true);

    liveSync.flightChanged(MEMBER);
    liveSync.flightHistoryChanged(MEMBER);

    LiveSyncTopic own = LiveSyncTopic.of(LiveSyncTopicClass.TRADE_ROUTES_OWN, MEMBER);
    verify(publisher).publishAfterCommit(own, List.of("flight"));
    verify(publisher).publishAfterCommit(own, List.of("flight-history"));
  }

  @Test
  void aUnitsChangedRouteListIsAnnouncedInTheUnitsRoomAndInTheRoomOfAllUnits() {
    UUID unit = UUID.randomUUID();
    when(tool.isEnabled()).thenReturn(true);

    liveSync.unitRoutesChanged(unit);

    verify(publisher)
        .publishAfterCommit(
            LiveSyncTopic.of(LiveSyncTopicClass.TRADE_ROUTES_UNIT, unit), List.of("list"));
    verify(publisher)
        .publishAfterCommit(
            LiveSyncTopic.global(LiveSyncTopicClass.TRADE_ROUTES_UNITS), List.of("list"));
  }

  @Test
  void aMissionsChangedRoutesAreAnnouncedToItsPageAndToItsOperation() {
    UUID mission = UUID.randomUUID();
    UUID operation = UUID.randomUUID();
    when(tool.isEnabled()).thenReturn(true);

    liveSync.missionRoutesChanged(mission, operation);

    verify(publisher)
        .publishAfterCommit(
            LiveSyncTopic.of(LiveSyncTopicClass.MISSION, mission), List.of("routes"));
    verify(publisher)
        .publishAfterCommit(
            LiveSyncTopic.of(LiveSyncTopicClass.OPERATION, operation), List.of("missions"));
  }

  @Test
  void aMissionWithoutAnOperationIsAnnouncedToItsOwnPageOnly() {
    UUID mission = UUID.randomUUID();
    when(tool.isEnabled()).thenReturn(true);

    liveSync.missionRoutesChanged(mission, null);

    verify(publisher)
        .publishAfterCommit(
            LiveSyncTopic.of(LiveSyncTopicClass.MISSION, mission), List.of("routes"));
    verifyNoMoreInteractions(publisher);
  }

  @Test
  void aMissionsFlightIsAnnouncedToItsPageAndLeavesTheBackend() {
    UUID mission = UUID.randomUUID();
    LiveSyncFanout fanout = mock(LiveSyncFanout.class);
    when(tool.isEnabled()).thenReturn(true);

    new TradeRouteLiveSync(new LiveSyncPublisher(fanout, new SimpleMeterRegistry()), tool)
        .missionFlightChanged(mission);

    verify(fanout)
        .publish(LiveSyncTopic.of(LiveSyncTopicClass.MISSION, mission), List.of("flight"));
  }

  @Test
  void theStartAndTheEndOfAMissionsFlightReachTheListOfItsRoutesAsWell() {
    UUID mission = UUID.randomUUID();
    LiveSyncFanout fanout = mock(LiveSyncFanout.class);
    when(tool.isEnabled()).thenReturn(true);

    new TradeRouteLiveSync(new LiveSyncPublisher(fanout, new SimpleMeterRegistry()), tool)
        .missionFlightStartedOrEnded(mission);

    verify(fanout)
        .publish(
            LiveSyncTopic.of(LiveSyncTopicClass.MISSION, mission), List.of("routes", "flight"));
    verifyNoMoreInteractions(fanout);
  }

  @Test
  void nothingIsPublishedWhileTheToolIsOff() {
    when(tool.isEnabled()).thenReturn(false);

    liveSync.dataVersionBuilt();
    liveSync.overheadsChanged(MEMBER);
    liveSync.savedChanged(MEMBER);
    liveSync.flightChanged(MEMBER);
    liveSync.flightHistoryChanged(MEMBER);
    liveSync.unitRoutesChanged(MEMBER);
    liveSync.missionRoutesChanged(MEMBER, MEMBER);
    liveSync.missionFlightChanged(MEMBER);
    liveSync.missionFlightStartedOrEnded(MEMBER);

    verifyNoInteractions(publisher);
  }
}
