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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.AttemptSchedule;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ExternalSyncRun;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ExternalSyncRunRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncSourceSystem;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

/**
 * Reads the last recorded attempt of the loaner matrix read, scheduled or "read now", whatever its
 * status (REQ-HANGAR-024).
 */
@Component
@RequiredArgsConstructor
public class LoanerMatrixAttempts {

  private final ExternalSyncRunRepository runs;

  /**
   * Reads the newest attempt by its start.
   *
   * @return the newest attempt, or {@code null} before the first read
   */
  public @Nullable ExternalSyncRun latest() {
    List<ExternalSyncRun> newest =
        runs.findBySourceSystemOrderByStartedAtDesc(SyncSourceSystem.RSI, PageRequest.of(0, 1));
    return newest.isEmpty() ? null : newest.getFirst();
  }

  /**
   * Reads the newest attempt as the schedule counts from it.
   *
   * @return the newest attempt's id and start, or {@code null} before the first read
   */
  public AttemptSchedule.@Nullable LastAttempt lastAttempt() {
    ExternalSyncRun latest = latest();
    return latest == null
        ? null
        : new AttemptSchedule.LastAttempt(latest.getId(), latest.getStartedAt());
  }
}
