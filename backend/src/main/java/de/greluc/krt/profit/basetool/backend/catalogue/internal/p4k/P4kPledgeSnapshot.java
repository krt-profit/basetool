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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import org.jetbrains.annotations.Nullable;

/**
 * The stamp of p4kx's curated {@code shipStorePledges} dataset (REQ-P4K-087): where its rows come
 * from, when they were captured and reviewed, and which revision of the curation they are.
 *
 * @param source the official source of the captured population, RSI's Ship Matrix
 * @param sourceRevision the SHA-256 digest of the original capture, lower-case hex
 * @param captureDate the capture date, {@code YYYY-MM-DD}
 * @param reviewedDate the date the review of the candidates completed, {@code YYYY-MM-DD}
 * @param revision the positive revision number of the curated rows
 * @param scope the population the review covers, {@code reviewedCandidates}
 */
public record P4kPledgeSnapshot(
    @Nullable String source,
    @Nullable String sourceRevision,
    @Nullable String captureDate,
    @Nullable String reviewedDate,
    @Nullable Integer revision,
    @Nullable String scope) {

  /** The part of the catalogue that holds the stamp. */
  public static final String DATASET = "shipStorePledges.snapshot";

  /** The only scope the dataset states: every reviewed candidate. */
  private static final String REVIEWED_CANDIDATES = "reviewedCandidates";

  /**
   * Whether the snapshot states the scope the import reads as the whole dataset.
   *
   * @return {@code true} for {@code reviewedCandidates}
   */
  public boolean coversReviewedCandidates() {
    return REVIEWED_CANDIDATES.equals(scope);
  }
}
