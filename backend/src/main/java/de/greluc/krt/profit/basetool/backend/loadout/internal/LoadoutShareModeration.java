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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.LoadoutAuditEventType;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.events.LoadoutNotices;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lists and closes the reports about shared loadouts and ends a share, for administrators
 * (REQ-LOADOUT-041, REQ-LOADOUT-043). Neither closes the other.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class LoadoutShareModeration {

  private static final String NO_OPEN_REPORT = "Open report not found";

  private final LoadoutReportLocks locks;
  private final LoadoutShareReportRepository reports;
  private final LoadoutRepository loadouts;
  private final LoadoutShips ships;
  private final LoadoutShares shares;
  private final UserRepository users;
  private final AuditRecorder auditRecorder;
  private final ApplicationEventPublisher eventPublisher;
  private final LoadoutLiveSync liveSync;
  private final Clock clock;

  /**
   * Lists the loadouts with open reports, the longest waiting first.
   *
   * @param page the page to read
   * @return the loadouts of the page
   */
  @Transactional(readOnly = true)
  public @NotNull Page<ReportedShareDto> list(@NotNull Pageable page) {
    Page<LoadoutShareReport> found = reports.findEarliestOpen(page);
    List<UUID> loadoutIds = found.map(LoadoutShareReport::getLoadoutId).getContent();
    Map<UUID, Long> open =
        reports.countOpenOf(loadoutIds).stream()
            .collect(Collectors.toMap(OpenReportCount::loadoutId, OpenReportCount::reports));
    Map<UUID, Loadout> current =
        loadouts.findAllById(loadoutIds).stream()
            .collect(Collectors.toMap(Loadout::getId, Function.identity()));
    Map<UUID, ReportMemberDto> members = members(found.getContent());
    Set<UUID> shared = shares.sharedAmong(loadoutIds);
    return found.map(report -> {
      Loadout loadout = current.get(report.getLoadoutId());
      return new ReportedShareDto(
          report.getLoadoutId(),
          report.getReportedName(),
          loadout == null ? null : loadout.getName(),
          report.getShipTypeName(),
          Objects.requireNonNull(members.get(report.getOwnerId())),
          report.getReporterId() == null ? null : members.get(report.getReporterId()),
          report.getText(),
          report.getReportedAt(),
          open.getOrDefault(report.getLoadoutId(), 1L),
          shared.contains(report.getLoadoutId()));
    });
  }

  /**
   * Closes every open report on a loadout. The share goes on.
   *
   * @param loadoutId the loadout, which may be gone
   * @param request the outcome and how many open reports the administrator saw
   * @throws NotFoundException when no report on it is open
   * @throws ObjectOptimisticLockingFailureException when another number of reports is open
   */
  public void close(@NotNull UUID loadoutId, @NotNull LoadoutReportsCloseRequest request) {
    locks.lockForClosing(loadoutId);
    LoadoutShareReport report =
        Entities.require(
            reports.findFirstByLoadoutIdAndClosedAtIsNullOrderByReportedAtAscIdAsc(loadoutId),
            NO_OPEN_REPORT);
    int closed = reports.closeOpenOf(loadoutId, request.outcome(), clock.instant());
    if (closed != request.openReports()) {
      throw new ObjectOptimisticLockingFailureException(LoadoutShareReport.class, loadoutId);
    }
    auditRecorder.record(
        LoadoutAuditEventType.LOADOUT_REPORTS_CLOSED,
        loadoutId,
        report.getShipTypeName(),
        report.getOwnerId(),
        AuditDetails.of("kind", LoadoutReportKind.SHARE)
            .with("outcome", request.outcome())
            .with("reports", closed));
    liveSync.reportsChanged();
  }

  /**
   * Ends the share of any member's loadout and tells its owner, who may share it again; without a
   * share nothing happens.
   *
   * @param loadoutId the loadout
   * @throws NotFoundException when there is no such loadout
   */
  public void endShare(@NotNull UUID loadoutId) {
    Ship ship = ships.lockOfAnyone(loadoutId);
    if (!shares.end(loadoutId)) {
      return;
    }
    UUID ownerId = ship.getOwner().getId();
    String shipType = ship.getShipType().getName();
    auditRecorder.record(
        LoadoutAuditEventType.LOADOUT_SHARE_ENDED,
        loadoutId,
        shipType,
        ownerId,
        AuditDetails.of("endedBy", LoadoutShareEnd.ADMIN));
    eventPublisher.publishEvent(LoadoutNotices.shareEndedByAdmin(ownerId, shipType));
    liveSync.loadoutsChanged(ownerId);
  }

  private @NotNull Map<UUID, ReportMemberDto> members(@NotNull List<LoadoutShareReport> found) {
    List<UUID> ids =
        found.stream()
            .flatMap(report -> Stream.of(report.getOwnerId(), report.getReporterId()))
            .filter(Objects::nonNull)
            .distinct()
            .toList();
    return users.findAllById(ids).stream()
        .collect(Collectors.toMap(User::getId, ReportMemberDto::of));
  }
}
