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
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import java.time.Clock;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lists and closes the reports about values, for administrators (REQ-LCALC-010). No report changes
 * a value.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class LoadoutValueModeration {

  private static final String NO_OPEN_REPORT = "Open report not found";

  private final LoadoutValueReportRepository reports;
  private final LoadoutDisputes disputes;
  private final UserRepository users;
  private final AuditRecorder auditRecorder;
  private final LoadoutLiveSync liveSync;
  private final Clock clock;

  /**
   * Lists the values with open reports, the longest waiting first.
   *
   * @param page the page to read
   * @return the values of the page
   */
  @Transactional(readOnly = true)
  public @NotNull Page<ReportedValueDto> list(@NotNull Pageable page) {
    return reports.findOpenValues(page);
  }

  /**
   * Lists the open reports of a value, the oldest first.
   *
   * @param reported the value
   * @param page the page to read
   * @return the reports of the page
   */
  @Transactional(readOnly = true)
  public @NotNull Page<ValueReportDto> reportsOf(
      @NotNull ReportedValue reported, @NotNull Pageable page) {
    Page<LoadoutValueReport> found = reports.findOpenOf(reported, page);
    Map<UUID, ReportMemberDto> reporters =
        users.findAllById(found.map(LoadoutValueReport::getReporterId).toSet()).stream()
            .collect(Collectors.toMap(User::getId, ReportMemberDto::of));
    return found.map(report ->
        new ValueReportDto(
            report.getId(),
            Objects.requireNonNull(reporters.get(report.getReporterId())),
            report.getCalculated(),
            report.getShown(),
            report.getText(),
            report.getSetup(),
            report.getReportedAt()));
  }

  /**
   * Closes every open report of a value. Rejecting takes the mark of a disputed value away.
   *
   * @param request the value, the outcome and how many open reports the administrator saw
   * @throws NotFoundException when no report of it is open
   * @throws ObjectOptimisticLockingFailureException when another number of reports is open
   */
  public void close(@NotNull ValueReportsCloseRequest request) {
    ReportedValue reported = request.reported();
    reports.lockShipType(reported.shipTypeId().hashCode());
    String shipType =
        Entities.require(
            reports.findOpenOf(reported, PageRequest.ofSize(1)).stream()
                .findFirst()
                .map(LoadoutValueReport::getShipTypeName),
            NO_OPEN_REPORT);
    int closed = reports.closeOpenOf(reported, request.outcome(), clock.instant());
    if (closed != request.openReports()) {
      throw new ObjectOptimisticLockingFailureException(
          LoadoutValueReport.class, reported.shipTypeId());
    }
    if (request.outcome() == LoadoutReportOutcome.REJECTED) {
      disputes.settle(reported);
    }
    auditRecorder.record(
        LoadoutAuditEventType.LOADOUT_REPORTS_CLOSED,
        null,
        shipType,
        null,
        AuditDetails.of("kind", LoadoutReportKind.VALUE)
            .with("outcome", request.outcome())
            .with("reports", closed)
            .with("value", reported.value()));
    liveSync.reportsChanged();
  }
}
