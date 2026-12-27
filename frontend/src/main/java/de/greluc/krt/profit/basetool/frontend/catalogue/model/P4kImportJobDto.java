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

package de.greluc.krt.profit.basetool.frontend.catalogue.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import de.greluc.krt.profit.basetool.frontend.kernel.model.BackendEnumAsString;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;

/**
 * Frontend mirror of the backend {@code P4kImportJobDto}, polled by the P4K import page: {@link
 * #result} is set once {@code SUCCEEDED}, {@link #failureReason} or {@link #errorMessage} once
 * {@code FAILED}.
 *
 * <p>Ids, enums and timestamps are carried as strings; unknown fields are ignored.
 *
 * @param id the job id
 * @param kind {@code PREVIEW} or {@code APPLY}
 * @param status {@code PENDING} / {@code RUNNING} / {@code SUCCEEDED} / {@code FAILED}
 * @param createItemsAndShips for an APPLY run, whether unmatched playable items and ships are
 *     created
 * @param overrideMassGuard for an APPLY run, whether the admin overrode the sweep's mass guard
 * @param overrideAppliedBuild for an APPLY run, whether the admin applied the newest applied run's
 *     Build again (REQ-P4K-107)
 * @param sourceFilename original upload filename for display, or {@code null}
 * @param fileSizeBytes size of the uploaded catalog in bytes, or {@code null}
 * @param previewJobId for an APPLY run, the preview it was launched from, else {@code null}
 * @param result the per-type reconciliation result once {@code SUCCEEDED}, else {@code null}
 * @param buildCheck for a {@code SUCCEEDED} preview, where its Build stands against the newest
 *     applied run (REQ-P4K-107); else {@code null}
 * @param outdated for a {@code SUCCEEDED} preview, whether a run was applied since it was computed,
 *     so that the mass-guard box would release nothing (REQ-P4K-012)
 * @param failureReason the known reason of a {@code FAILED} run, whose text the page has
 *     (REQ-P4K-122), else {@code null}
 * @param errorMessage the message of a {@code FAILED} run without a known reason, else {@code null}
 * @param applied for a {@code FAILED} APPLY run, whether its data were committed
 * @param createdAt ISO-8601 instant the run was enqueued
 * @param startedAt ISO-8601 instant the worker began, or {@code null}
 * @param finishedAt ISO-8601 instant the worker finished, or {@code null}
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@DtoMirror
public record P4kImportJobDto(
    String id,
    @BackendEnumAsString String kind,
    @BackendEnumAsString String status,
    boolean createItemsAndShips,
    boolean overrideMassGuard,
    boolean overrideAppliedBuild,
    String sourceFilename,
    Long fileSizeBytes,
    String previewJobId,
    P4kImportResultDto result,
    BuildCheck buildCheck,
    boolean outdated,
    @BackendEnumAsString String failureReason,
    String errorMessage,
    boolean applied,
    String createdAt,
    String startedAt,
    String finishedAt) {

  /**
   * Where a finished preview's Build stands against the newest applied run, the one with the
   * highest change number (REQ-P4K-107).
   *
   * @param standing {@code NEWER}, {@code ALREADY_APPLIED} or {@code OLDER}
   * @param appliedChangeNumber that run's change number, or {@code null} before the first run
   * @param appliedVersion that run's Build version, or {@code null} before the first run
   * @param appliedAt ISO-8601 instant that run was applied, or {@code null} before the first run
   */
  @JsonIgnoreProperties(ignoreUnknown = true)
  public record BuildCheck(
      @BackendEnumAsString String standing,
      Long appliedChangeNumber,
      String appliedVersion,
      String appliedAt) {}
}
