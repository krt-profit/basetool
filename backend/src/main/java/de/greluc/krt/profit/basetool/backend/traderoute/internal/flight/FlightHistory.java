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

import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightHistoryDetail;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightHistoryLine;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteLiveSync;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.RouteEcho;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.RouteReopening;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.RouteWriteBack;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.StoredRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteLabel;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteService;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteSummary;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The ended flights of each member (REQ-TRADE-150, REQ-TRADE-151). An entry of another member
 * answers like one that does not exist.
 */
@Service
@RequiredArgsConstructor
public class FlightHistory {

  private static final String NOT_FOUND = "Flight not found";

  private final EndedFlightRepository history;
  private final RouteReopening reopening;
  private final RouteWriteBack writeBack;
  private final SavedRouteService saved;
  private final TradeRouteLiveSync liveSync;

  /**
   * Lists a member's ended flights.
   *
   * @param memberId the member
   * @return the entries, the last ended first
   */
  @NotNull
  @Unmodifiable
  @Transactional(readOnly = true)
  public List<FlightHistoryLine> list(@NotNull UUID memberId) {
    return List.copyOf(history.findLines(memberId));
  }

  /**
   * Shows an ended flight with what was traded.
   *
   * @param memberId the member
   * @param entryId the entry
   * @return the flight
   */
  @NotNull
  @Transactional(readOnly = true)
  public FlightHistoryDetail show(@NotNull UUID memberId, @NotNull UUID entryId) {
    return detailOf(own(memberId, entryId));
  }

  /**
   * Shows every ended flight of a member with what was traded.
   *
   * @param memberId the member
   * @return the flights, the last ended first
   */
  @NotNull
  @Unmodifiable
  @Transactional(readOnly = true)
  public List<FlightHistoryDetail> details(@NotNull UUID memberId) {
    return history.findByUserIdOrderByEndedAtDescId(memberId).stream()
        .map(FlightHistory::detailOf)
        .toList();
  }

  @NotNull
  static FlightHistoryDetail detailOf(@NotNull EndedFlight entry) {
    return new FlightHistoryDetail(
        new FlightHistoryLine(
            entry.getId(),
            entry.getTitle(),
            entry.getSourceKind(),
            entry.getOutcome(),
            entry.getStopReached(),
            entry.getStopCount(),
            entry.getShipCount(),
            entry.getEarnedProfit(),
            entry.getPlannedProfit(),
            entry.getEndedAt()),
        entry.getRequest(),
        entry.getShips(),
        entry.getRoute(),
        entry.getDataVersion(),
        entry.getTrades());
  }

  /**
   * Deletes an entry for good.
   *
   * @param memberId the member
   * @param entryId the entry
   */
  @Transactional
  public void delete(@NotNull UUID memberId, @NotNull UUID entryId) {
    history.delete(own(memberId, entryId));
    liveSync.flightHistoryChanged(memberId);
  }

  /**
   * Plans the cargo of an ended flight's stops on today's data; no flight starts.
   *
   * @param owner who asks
   * @param entryId the entry
   * @return the job
   */
  @NotNull
  @Transactional(readOnly = true)
  public RouteJob planAgain(@NotNull JobOwner owner, @NotNull UUID entryId) {
    return reopening
        .reopen(
            new StoredRoute(entryId, 0, contentOf(own(owner.memberId(), entryId))),
            owner,
            RouteEcho.FULL)
        .job();
  }

  /**
   * Saves the final route of an ended flight with its cargo planned anew on today's data.
   *
   * @param owner the member
   * @param entryId the entry
   * @param label what the member calls the route
   * @return the saved route
   * @throws de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException when no
   *     cargo can be planned for its stops, or the member keeps too many routes already
   */
  @NotNull
  public SavedRouteSummary save(
      @NotNull JobOwner owner, @NotNull UUID entryId, @NotNull SavedRouteLabel label) {
    RouteContent plan = writeBack.planOf(contentOf(own(owner.memberId(), entryId)), owner);
    return saved.save(owner.memberId(), plan, label);
  }

  @NotNull
  private EndedFlight own(@NotNull UUID memberId, @NotNull UUID entryId) {
    return Entities.require(history.findByIdAndUserId(entryId, memberId), NOT_FOUND);
  }

  @NotNull
  private static RouteContent contentOf(@NotNull EndedFlight entry) {
    return new RouteContent(
        entry.getRequest().withStopTimes(null),
        entry.getShips(),
        entry.getRoute(),
        entry.getDataVersion());
  }
}
