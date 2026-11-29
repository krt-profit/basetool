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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.ExternalSyncRun;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncRunDto;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads the tab „Revisionen" of the page „Loaner-Matrix" (REQ-HANGAR-026, REQ-HANGAR-029). */
@Service
@RequiredArgsConstructor
public class LoanerMatrixOverviewService {

  /** Most revisions the tab lists; at the article's pace of a few a year, every one. */
  public static final int MAX_LISTED_REVISIONS = 100;

  private final LoanerMatrixRevisionRepository revisions;
  private final LoanerMatrixAttempts attempts;
  private final LoanerMatrixSchedule schedule;
  private final LoanerMatrixProperties properties;
  private final LoanerMatrixTextReads texts;

  /**
   * Reads the last read, the next scheduled one, the kept revisions without any raw body and the
   * open texts of the newest revision.
   *
   * @return the tab's content
   */
  @Transactional(readOnly = true)
  public @NotNull LoanerMatrixOverviewDto overview() {
    ExternalSyncRun latest = attempts.latest();
    Instant nextReadAt =
        latest == null || !Boolean.TRUE.equals(properties.schedulerEnabled())
            ? null
            : schedule.regularNext(
                new LoanerMatrixSchedule.LastAttempt(latest.getId(), latest.getStartedAt()));
    List<LoanerMatrixRevisionDto> listed =
        revisions.findSummaries(PageRequest.of(0, MAX_LISTED_REVISIONS));
    return new LoanerMatrixOverviewDto(
        latest == null ? null : SyncRunDto.from(latest),
        nextReadAt,
        revisions.count(),
        listed,
        texts.count(),
        listed.isEmpty() ? List.of() : texts.openTextsOf(listed.getFirst().id()));
  }
}
