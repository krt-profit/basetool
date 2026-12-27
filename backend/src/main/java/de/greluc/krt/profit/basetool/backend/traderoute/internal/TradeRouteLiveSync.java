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

import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Tells open route pages what changed, only while the tool is switched on (REQ-TRADE-183,
 * REQ-TRADE-186), and the open admin page about the switch itself (REQ-TRADE-167).
 */
@Component
@RequiredArgsConstructor
public class TradeRouteLiveSync {

  private static final String DATA = "data";
  private static final String JOBS = "jobs";
  private static final String OVERHEADS = "overheads";
  private static final String SAVED = "saved";
  private static final String SHARES = "shares";
  private static final String REPORTS = "reports";
  private static final String FLIGHT = "flight";
  private static final String FLIGHT_HISTORY = "flight-history";
  private static final String LIST = "list";
  private static final String ROUTES = "routes";
  private static final String MISSIONS = "missions";
  private static final String SWITCH = "switch";

  private final LiveSyncPublisher publisher;
  private final TradeRouteSwitch tool;

  /**
   * Announces a new data version to every open route page. The data is held in memory, so there is
   * no commit to wait for.
   */
  void dataVersionBuilt() {
    if (tool.isEnabled()) {
      publisher.publish(LiveSyncTopic.global(LiveSyncTopicClass.TRADE_ROUTES_DATA), List.of(DATA));
    }
  }

  /**
   * Announces a flip of the switch to every open admin page once the transaction is committed,
   * whatever the switch is now.
   */
  void switchChanged() {
    publisher.publishAfterCommit(
        LiveSyncTopic.global(LiveSyncTopicClass.TRADE_ROUTES_ADMIN), List.of(SWITCH));
  }

  /**
   * Announces a job's new status or result to its member's own pages. The job is stored already, so
   * there is no commit to wait for.
   *
   * @param memberId the member
   */
  public void jobsChanged(@NotNull UUID memberId) {
    if (tool.isEnabled()) {
      publisher.publish(
          LiveSyncTopic.of(LiveSyncTopicClass.TRADE_ROUTES_OWN, memberId), List.of(JOBS));
    }
  }

  /**
   * Announces a member's changed stop overheads to the member's own pages.
   *
   * @param memberId the member
   */
  void overheadsChanged(@NotNull UUID memberId) {
    if (tool.isEnabled()) {
      publisher.publishAfterCommit(
          LiveSyncTopic.of(LiveSyncTopicClass.TRADE_ROUTES_OWN, memberId), List.of(OVERHEADS));
    }
  }

  /**
   * Announces that a member's saved routes changed, once the transaction is committed.
   *
   * @param memberId the member
   */
  public void savedChanged(@NotNull UUID memberId) {
    if (tool.isEnabled()) {
      publisher.publishAfterCommit(
          LiveSyncTopic.of(LiveSyncTopicClass.TRADE_ROUTES_OWN, memberId), List.of(SAVED));
    }
  }

  /**
   * Announces that a member shared a route or ended a share, once the transaction is committed.
   *
   * @param memberId the member
   */
  public void sharesChanged(@NotNull UUID memberId) {
    if (tool.isEnabled()) {
      publisher.publishAfterCommit(
          LiveSyncTopic.of(LiveSyncTopicClass.TRADE_ROUTES_OWN, memberId), List.of(SHARES));
    }
  }

  /**
   * Announces that the route a member flies changed or ended, once the transaction is committed.
   *
   * @param memberId the member
   */
  public void flightChanged(@NotNull UUID memberId) {
    if (tool.isEnabled()) {
      publisher.publishAfterCommit(
          LiveSyncTopic.of(LiveSyncTopicClass.TRADE_ROUTES_OWN, memberId), List.of(FLIGHT));
    }
  }

  /**
   * Announces that a member's flight history changed, once the transaction is committed.
   *
   * @param memberId the member
   */
  public void flightHistoryChanged(@NotNull UUID memberId) {
    if (tool.isEnabled()) {
      publisher.publishAfterCommit(
          LiveSyncTopic.of(LiveSyncTopicClass.TRADE_ROUTES_OWN, memberId), List.of(FLIGHT_HISTORY));
    }
  }

  /**
   * Announces that an org unit's route list changed, to the unit's room and to the readers of every
   * unit, once the transaction is committed.
   *
   * @param orgUnitId the org unit
   */
  public void unitRoutesChanged(@NotNull UUID orgUnitId) {
    if (tool.isEnabled()) {
      publisher.publishAfterCommit(
          LiveSyncTopic.of(LiveSyncTopicClass.TRADE_ROUTES_UNIT, orgUnitId), List.of(LIST));
      publisher.publishAfterCommit(
          LiveSyncTopic.global(LiveSyncTopicClass.TRADE_ROUTES_UNITS), List.of(LIST));
    }
  }

  /**
   * Announces that a mission's routes changed, to the pages of the mission and of its operation,
   * once the transaction is committed.
   *
   * @param missionId the mission
   * @param operationId its operation, or {@code null}
   */
  public void missionRoutesChanged(@NotNull UUID missionId, @Nullable UUID operationId) {
    if (!tool.isEnabled()) {
      return;
    }
    publisher.publishAfterCommit(
        LiveSyncTopic.of(LiveSyncTopicClass.MISSION, missionId), List.of(ROUTES));
    if (operationId != null) {
      publisher.publishAfterCommit(
          LiveSyncTopic.of(LiveSyncTopicClass.OPERATION, operationId), List.of(MISSIONS));
    }
  }

  /**
   * Announces that the flight of one of a mission's routes changed, once the transaction is
   * committed (REQ-TRADE-144).
   *
   * @param missionId the mission
   */
  public void missionFlightChanged(@NotNull UUID missionId) {
    announceToMission(missionId, List.of(FLIGHT));
  }

  /**
   * Announces that the flight of one of a mission's routes started or ended, which the list of the
   * routes shows as well, once the transaction is committed (REQ-TRADE-144, REQ-TRADE-185).
   *
   * @param missionId the mission
   */
  public void missionFlightStartedOrEnded(@NotNull UUID missionId) {
    announceToMission(missionId, List.of(ROUTES, FLIGHT));
  }

  private void announceToMission(@NotNull UUID missionId, @NotNull List<String> sections) {
    if (tool.isEnabled()) {
      publisher.publishAfterCommit(
          LiveSyncTopic.of(LiveSyncTopicClass.MISSION, missionId), sections);
    }
  }

  /**
   * Announces that a member reported on a stop or deleted a report, once the transaction is
   * committed.
   *
   * @param memberId the member
   */
  public void reportsChanged(@NotNull UUID memberId) {
    if (tool.isEnabled()) {
      publisher.publishAfterCommit(
          LiveSyncTopic.of(LiveSyncTopicClass.TRADE_ROUTES_OWN, memberId), List.of(REPORTS));
    }
  }
}
