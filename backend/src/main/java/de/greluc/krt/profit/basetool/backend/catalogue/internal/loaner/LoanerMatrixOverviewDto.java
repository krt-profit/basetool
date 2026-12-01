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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncRunDto;
import java.time.Instant;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The tab „Revisionen" of the page „Loaner-Matrix": the reads, the waiting revision, the revision
 * in force, the kept revisions and the open texts of the newest one (REQ-HANGAR-026,
 * REQ-HANGAR-029, REQ-HANGAR-033).
 *
 * @param lastRead the newest read attempt, or {@code null} before the first read
 * @param nextReadAt when the scheduled read falls next, or {@code null} before the first read or
 *     while the schedule is switched off
 * @param pending the waiting revision's frame, or {@code null} when none waits
 * @param applied the revision in force, or {@code null} before the first applied one
 * @param revisionCount how many revisions are kept
 * @param revisions the newest kept revisions with their states, newest first, at most {@value
 *     LoanerMatrixOverviewService#MAX_LISTED_REVISIONS}
 * @param textCount how many distinct texts the kept revisions hold, for the tab „Texte"
 * @param pairTypeCount how many granting types the tab „Paare" lists
 * @param openTexts the newest revision's texts that wait for a confirmation, in the article's order
 */
public record LoanerMatrixOverviewDto(
    @Nullable SyncRunDto lastRead,
    @Nullable Instant nextReadAt,
    @Nullable LoanerMatrixPendingDto pending,
    @Nullable LoanerMatrixAppliedDto applied,
    long revisionCount,
    @NotNull @Unmodifiable List<LoanerRevisionHistoryDto> revisions,
    long textCount,
    long pairTypeCount,
    @NotNull @Unmodifiable List<LoanerMatrixTextDto> openTexts) {

  /**
   * Copies the lists so the overview stays immutable.
   *
   * @param lastRead the newest read attempt, or {@code null}
   * @param nextReadAt when the scheduled read falls next, or {@code null}
   * @param pending the waiting revision's frame, or {@code null}
   * @param applied the revision in force, or {@code null}
   * @param revisionCount how many revisions are kept
   * @param revisions the newest kept revisions with their states, newest first
   * @param textCount how many distinct texts the kept revisions hold
   * @param pairTypeCount how many granting types the tab „Paare" lists
   * @param openTexts the newest revision's open texts
   */
  public LoanerMatrixOverviewDto {
    revisions = List.copyOf(revisions);
    openTexts = List.copyOf(openTexts);
  }
}
