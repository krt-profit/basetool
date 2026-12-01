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
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** What one conditional read of the RSI article answered (REQ-HANGAR-021). */
public sealed interface LoanerArticleResponse {

  /** The article is unchanged since the {@code ETag} the read sent ({@code 304}). */
  record NotModified() implements LoanerArticleResponse {}

  /**
   * The article as the Help Center API returned it ({@code 200}).
   *
   * @param etag the response's {@code ETag}, or {@code null} when it carries none
   * @param updatedAt the article's {@code updated_at}
   * @param body the article's HTML body, or {@code null} when the article carries none
   */
  record Fetched(@Nullable String etag, @NotNull Instant updatedAt, @Nullable String body)
      implements LoanerArticleResponse {}
}
