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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportFailure;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobStatus;
import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One asynchronous P4K catalog-import run, as polled by the admin page.
 *
 * @param id the job id
 * @param kind whether the run previews or applies the catalog
 * @param status the lifecycle status
 * @param createItemsAndShips for an APPLY run, whether unmatched playable items and ships are
 *     created
 * @param overrideMassGuard for an APPLY run, whether the admin overrode the sweep's mass guard
 * @param overrideAppliedBuild for an APPLY run, whether the admin applied the newest applied run's
 *     Build again (REQ-P4K-107)
 * @param sourceFilename original upload filename, or {@code null}
 * @param fileSizeBytes size of the uploaded catalog in bytes, or {@code null}
 * @param previewJobId for an APPLY run, the preview it was launched from, else {@code null}
 * @param result the per-type result once {@code SUCCEEDED}, else {@code null}
 * @param buildCheck for a {@code SUCCEEDED} preview whose result names its Build, where that Build
 *     stands against the newest applied run (REQ-P4K-107); else {@code null}
 * @param outdated for a {@code SUCCEEDED} preview, whether a run was applied since it was computed,
 *     so that the mass-guard box would release nothing (REQ-P4K-012)
 * @param failureReason the known reason of a {@code FAILED} run, else {@code null}
 * @param errorMessage the message of a {@code FAILED} run without a known reason, else {@code null}
 * @param applied for a {@code FAILED} APPLY run, whether its data were committed, so that only the
 *     work after the commit is missing (REQ-P4K-122)
 * @param createdAt when the run was enqueued
 * @param startedAt when the worker began, or {@code null}
 * @param finishedAt when the worker finished, or {@code null}
 */
public record P4kImportJobDto(
    UUID id,
    P4kImportJobKind kind,
    P4kImportJobStatus status,
    boolean createItemsAndShips,
    boolean overrideMassGuard,
    boolean overrideAppliedBuild,
    @Nullable String sourceFilename,
    Long fileSizeBytes,
    UUID previewJobId,
    @Nullable P4kImportResultDto result,
    @Nullable BuildCheck buildCheck,
    boolean outdated,
    @Nullable P4kImportFailure failureReason,
    @Nullable String errorMessage,
    boolean applied,
    Instant createdAt,
    Instant startedAt,
    Instant finishedAt) {

  /**
   * Where a finished preview's Build stands against the newest applied run, the one with the
   * highest change number (REQ-P4K-107).
   *
   * @param standing whether the preview's Build is newer than, the same as or older than that run's
   * @param appliedChangeNumber that run's change number, or {@code null} before the first run
   * @param appliedVersion that run's Build version, or {@code null} before the first run
   * @param appliedAt when that run was applied, or {@code null} before the first run
   */
  public record BuildCheck(
      @NotNull P4kBuildStanding standing,
      @Nullable Long appliedChangeNumber,
      @Nullable String appliedVersion,
      @Nullable Instant appliedAt) {}
}
