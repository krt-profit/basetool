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

import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One kept revision as the page „Loaner-Matrix" lists it, without its raw body (REQ-HANGAR-026).
 *
 * @param id the revision
 * @param stamp the "Last Updated" line as plain text, or {@code null} when the body has none
 * @param articleUpdatedAt the article's {@code updated_at} when the revision was first read
 * @param firstReadAt when a read first returned the revision's content
 * @param lastReadAt when a read last confirmed it
 * @param rowCount the number of table rows below the header
 */
public record LoanerMatrixRevisionDto(
    @NotNull UUID id,
    @Nullable String stamp,
    @NotNull Instant articleUpdatedAt,
    @NotNull Instant firstReadAt,
    @NotNull Instant lastReadAt,
    int rowCount) {

  /**
   * Reads a kept revision without its raw body.
   *
   * @param revision the stored revision
   * @return its list form
   */
  static @NotNull LoanerMatrixRevisionDto of(@NotNull LoanerMatrixRevision revision) {
    return new LoanerMatrixRevisionDto(
        revision.getId(),
        revision.getStamp(),
        revision.getArticleUpdatedAt(),
        revision.getFirstReadAt(),
        revision.getLastReadAt(),
        revision.getRowCount());
  }
}
