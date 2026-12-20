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

package de.greluc.krt.profit.basetool.backend.exchange.internal.catalog;

import java.time.Duration;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** How long a superseded snapshot version stays readable (REQ-CATX-007). */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ExchangeCatalogRetention {

  /** A superseded version stays readable for seven days after it was superseded. */
  static final Duration READABLE_AFTER_SUPERSEDED = Duration.ofDays(7);

  /**
   * Tells whether a version can no longer be read.
   *
   * @param supersededAt when the version was superseded, or {@code null} for the current one
   * @param now the current time
   * @return {@code true} once seven days have passed since it was superseded
   */
  static boolean expired(@Nullable Instant supersededAt, @NotNull Instant now) {
    return supersededAt != null && !now.isBefore(supersededAt.plus(READABLE_AFTER_SUPERSEDED));
  }

  /**
   * Returns the superseding time before which the nightly purge deletes a version.
   *
   * @param now the current time
   * @return seven days before {@code now}
   */
  @NotNull
  static Instant purgeCutoff(@NotNull Instant now) {
    return now.minus(READABLE_AFTER_SUPERSEDED);
  }
}
