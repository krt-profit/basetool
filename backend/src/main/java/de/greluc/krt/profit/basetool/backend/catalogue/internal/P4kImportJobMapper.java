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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJob;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kChangeNumber;
import de.greluc.krt.profit.basetool.logging.ParseFailures;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Converts {@link P4kImportJob} entities to {@link P4kImportJobDto}. Hand-written rather than a
 * MapStruct mapper on purpose: the job's {@code result_json} column is stored as plain JSON text
 * and must be <em>deserialized</em> back into a {@link P4kImportResultDto}, which MapStruct cannot
 * do, so the {@link ObjectMapper} is wired in by constructor and used in {@link #parseResult}. A
 * finished preview also gets its Build compared with the newest applied run (REQ-P4K-107), and a
 * failed APPLY whether its run was committed (REQ-P4K-122); each is read once per mapping call.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class P4kImportJobMapper {

  private final ObjectMapper objectMapper;
  private final P4kBuildOrder buildOrder;
  private final P4kImportRunRepository runRepository;

  /**
   * Maps one job entity to its boundary DTO, deserializing the stored result when the run has
   * succeeded.
   *
   * @param job the job entity
   * @return the DTO view
   */
  @NotNull
  public P4kImportJobDto toDto(@NotNull P4kImportJob job) {
    return toDtos(List.of(job)).getFirst();
  }

  /**
   * Maps a list of job entities to DTOs, preserving order. The newest applied run is read once, and
   * only when a finished preview is among the jobs; the runs of the failed APPLYs likewise.
   *
   * @param jobs the job entities
   * @return the DTO views
   */
  @NotNull
  public List<P4kImportJobDto> toDtos(@NotNull List<P4kImportJob> jobs) {
    P4kImportRun newest =
        jobs.stream().anyMatch(P4kImportJobMapper::isFinishedPreview)
            ? buildOrder.newestAppliedRun().orElse(null)
            : null;
    Set<UUID> applied = appliedAmong(jobs);
    return jobs.stream()
        .map(job -> mapAgainst(job, newest, isFailedApply(job) && applied.contains(job.getId())))
        .toList();
  }

  /**
   * Finds the failed APPLYs whose run was committed.
   *
   * @param jobs the job entities
   * @return the ids of those jobs
   */
  @NotNull
  private Set<UUID> appliedAmong(@NotNull List<P4kImportJob> jobs) {
    List<UUID> failed =
        jobs.stream().filter(P4kImportJobMapper::isFailedApply).map(P4kImportJob::getId).toList();
    return failed.isEmpty() ? Set.of() : runRepository.findJobIdsAmong(failed);
  }

  /**
   * Maps one job entity against the runs already read.
   *
   * @param job the job entity
   * @param newest the newest applied run, or {@code null} when none exists or the job needs none
   * @param applied whether the job is a failed APPLY whose run was committed
   * @return the DTO view
   */
  @NotNull
  private P4kImportJobDto mapAgainst(
      @NotNull P4kImportJob job, @Nullable P4kImportRun newest, boolean applied) {
    P4kImportResultDto result = parseResult(job.getResultJson());
    return new P4kImportJobDto(
        job.getId(),
        job.getKind(),
        job.getStatus(),
        job.isCreateItemsAndShips(),
        job.isOverrideMassGuard(),
        job.isOverrideAppliedBuild(),
        job.getSourceFilename(),
        job.getFileSizeBytes(),
        job.getPreviewJobId(),
        result,
        isFinishedPreview(job) ? buildCheck(result, newest) : null,
        job.getFailureReason(),
        job.getErrorMessage(),
        applied,
        job.getCreatedAt(),
        job.getStartedAt(),
        job.getFinishedAt());
  }

  /**
   * Tells whether a job is a preview that finished, the only job an admin applies.
   *
   * @param job the job entity
   * @return {@code true} for a {@code SUCCEEDED} preview
   */
  private static boolean isFinishedPreview(@NotNull P4kImportJob job) {
    return job.getKind() == P4kImportJobKind.PREVIEW
        && job.getStatus() == P4kImportJobStatus.SUCCEEDED;
  }

  /**
   * Tells whether a job is an APPLY that failed, the only job whose run is looked up.
   *
   * @param job the job entity
   * @return {@code true} for a {@code FAILED} APPLY
   */
  private static boolean isFailedApply(@NotNull P4kImportJob job) {
    return job.getKind() == P4kImportJobKind.APPLY && job.getStatus() == P4kImportJobStatus.FAILED;
  }

  /**
   * Compares a finished preview's Build with the newest applied run (REQ-P4K-107).
   *
   * @param result the preview's result, or {@code null} when it could not be read
   * @param newest the newest applied run, or {@code null} before the first run
   * @return the comparison, or {@code null} when the result names no Build with a readable change
   *     number
   */
  @Nullable
  private static P4kImportJobDto.BuildCheck buildCheck(
      @Nullable P4kImportResultDto result, @Nullable P4kImportRun newest) {
    P4kImportResultDto.Build build = result == null ? null : result.build();
    Long changeNumber = build == null ? null : P4kChangeNumber.parse(build.changeNumber());
    if (changeNumber == null) {
      return null;
    }
    if (newest == null) {
      return new P4kImportJobDto.BuildCheck(P4kBuildStanding.NEWER, null, null, null);
    }
    return new P4kImportJobDto.BuildCheck(
        P4kBuildStanding.of(changeNumber, newest.getChangeNumber()),
        newest.getChangeNumber(),
        newest.getBuildVersion(),
        newest.getAppliedAt());
  }

  /**
   * Deserializes a stored {@code result_json} into a {@link P4kImportResultDto}; blank or
   * unparseable values yield {@code null}, the latter logged.
   *
   * @param resultJson the stored JSON, or {@code null}
   * @return the parsed result, or {@code null}
   */
  @Nullable
  private P4kImportResultDto parseResult(@Nullable String resultJson) {
    if (resultJson == null || resultJson.isBlank()) {
      return null;
    }
    try {
      return objectMapper.readValue(resultJson, P4kImportResultDto.class);
    } catch (JacksonException e) {
      log.warn(
          "P4K import job: stored result_json could not be parsed ({})", ParseFailures.describe(e));
      return null;
    }
  }
}
