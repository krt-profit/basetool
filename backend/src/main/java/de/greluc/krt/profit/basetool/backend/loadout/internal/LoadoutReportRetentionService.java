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
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Deletes the reports that were closed long ago; an open one stays (REQ-LOADOUT-049). */
@Service
@RequiredArgsConstructor
public class LoadoutReportRetentionService {

  private final LoadoutShareReportRepository shareReports;
  private final LoadoutValueReportRepository valueReports;
  private final AuditRecorder auditRecorder;

  /**
   * Deletes the reports closed before a time and records one summary when there were any.
   *
   * @param cutoff the time
   * @return the reports deleted
   */
  @Transactional
  public int deleteClosedBefore(@NotNull Instant cutoff) {
    int deleted = shareReports.deleteClosedBefore(cutoff) + valueReports.deleteClosedBefore(cutoff);
    if (deleted > 0) {
      auditRecorder.record(
          LoadoutAuditEventType.LOADOUT_REPORT_CLEANUP_FINISHED,
          null,
          null,
          null,
          AuditDetails.of("reports", deleted));
    }
    return deleted;
  }
}
