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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What the mass guard releases in one run (REQ-P4K-012).
 *
 * @param basedOnRunId the newest applied run when the run starts, {@code null} before the first
 * @param released the kinds and tables the admin's box releases, each with the rows the preview
 *     showed
 * @param ignored why the ticked box releases nothing, {@code null} when it counts or is not ticked
 */
record P4kMassGuardRelease(
    @Nullable UUID basedOnRunId,
    @NotNull Map<P4kMassGuard.Guarded, Integer> released,
    @Nullable P4kMassGuardIgnored ignored) {

  /**
   * Releases nothing, as a run without the box does.
   *
   * @param newestRunId the newest applied run, {@code null} before the first
   * @return the release
   */
  @NotNull
  static P4kMassGuardRelease none(@Nullable UUID newestRunId) {
    return new P4kMassGuardRelease(newestRunId, Map.of(), null);
  }

  /**
   * Releases what the applied preview named, unless a run was applied after it was computed.
   *
   * @param preview the preview's result, or {@code null} when none can be read
   * @param newestRunId the newest applied run, {@code null} before the first
   * @return the release
   */
  @NotNull
  static P4kMassGuardRelease ofBox(
      @Nullable P4kImportResultDto preview, @Nullable UUID newestRunId) {
    if (preview == null) {
      return ignored(newestRunId, P4kMassGuardIgnored.PREVIEW_UNREADABLE);
    }
    if (!Objects.equals(preview.basedOnRunId(), newestRunId)) {
      return ignored(newestRunId, P4kMassGuardIgnored.PREVIEW_OUTDATED);
    }
    return new P4kMassGuardRelease(newestRunId, P4kMassGuard.namedBy(preview), null);
  }

  /**
   * Tells why the ticked box did not count, or not everywhere.
   *
   * @param guard the run's guard, once every kind and table is decided
   * @return the reason, {@code null} when the box counts as ticked or is not ticked
   */
  @Nullable
  P4kMassGuardIgnored ignoredAfter(@NotNull P4kMassGuard guard) {
    return guard.isOutgrown() ? P4kMassGuardIgnored.REMOVAL_GREW : ignored;
  }

  @NotNull
  private static P4kMassGuardRelease ignored(
      @Nullable UUID newestRunId, @NotNull P4kMassGuardIgnored reason) {
    return new P4kMassGuardRelease(newestRunId, Map.of(), reason);
  }
}
