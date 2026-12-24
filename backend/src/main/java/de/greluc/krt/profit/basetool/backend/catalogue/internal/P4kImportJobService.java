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

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportFailure;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJob;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBuild;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.livesync.api.AdminDashboardLiveSync;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Transactional lifecycle and persistence of asynchronous P4K catalogue-import jobs ({@link
 * P4kImportJob} + {@link P4kImportJobPayload}): creation, the {@code PENDING → RUNNING → SUCCEEDED
 * | FAILED} transitions, payload handling, pruning and startup reconciliation.
 *
 * <p>Each transition is its own short transaction, so polling sees it immediately and a rolled-back
 * apply never reverts it. An APPLY job works on its own copy of the preview's payload.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class P4kImportJobService {

  /** How long finished / abandoned import jobs (and payloads) are kept before the prune sweep. */
  private static final Duration RETENTION = Duration.ofDays(7);

  /** Maximum stored length of the display filename (matches the {@code source_filename} column). */
  private static final int MAX_FILENAME_LENGTH = 255;

  /** The statuses of a job that has not ended. */
  private static final List<P4kImportJobStatus> ACTIVE =
      List.of(P4kImportJobStatus.PENDING, P4kImportJobStatus.RUNNING);

  private final P4kImportJobRepository jobRepository;
  private final P4kImportJobPayloadRepository payloadRepository;
  private final MeterRegistry meterRegistry;
  private final AdminDashboardLiveSync adminDashboardLiveSync;
  private final AuditRecorder auditRecorder;

  /**
   * Enqueues a new {@link P4kImportJobKind#PREVIEW PREVIEW} job in state {@link
   * P4kImportJobStatus#PENDING PENDING}, persisting the gate-checked upload, compressed, into the
   * payload side table, and records the enqueue as a {@code CATALOGUE} audit event with the job as
   * subject and the Build (REQ-P4K-046). The returned job is committed when this method returns, so
   * the async worker (triggered afterwards) is guaranteed to see the row.
   *
   * @param upload the upload the gate accepted
   * @param filename the original upload filename for display, or {@code null}
   * @param createdBy JWT {@code sub} of the enqueuing administrator
   * @return the persisted preview job
   */
  @Transactional
  @NotNull
  public P4kImportJob createPreviewJob(
      @NotNull P4kAcceptedUpload upload, @Nullable String filename, @NotNull UUID createdBy) {
    P4kImportJob job = new P4kImportJob();
    job.setKind(P4kImportJobKind.PREVIEW);
    job.setStatus(P4kImportJobStatus.PENDING);
    job.setSourceFilename(trimFilename(filename));
    job.setFileSizeBytes(upload.getUploadedBytes());
    job.setCreatedBy(createdBy);
    jobRepository.save(job);

    P4kImportJobPayload payload = new P4kImportJobPayload();
    payload.setJobId(job.getId());
    payload.setContent(upload.getStoredPayload());
    payloadRepository.save(payload);
    P4kBuild build = upload.getBuild();
    auditRecorder.record(
        CatalogueAuditEventType.CATALOGUE_P4K_PREVIEW_ENQUEUED,
        job.getId(),
        build.version(),
        null,
        AuditDetails.of("branch", build.branch()).with("change", build.changeNumber()));
    return job;
  }

  /**
   * Enqueues an {@link P4kImportJobKind#APPLY APPLY} job for a finished preview, copying that
   * preview's stored upload onto the new job (database-side, see {@link
   * P4kImportJobPayloadRepository#copyPayload}). The returned job is committed on return.
   *
   * @param previewJobId the SUCCEEDED preview job to apply
   * @param choices the boxes the administrator ticked
   * @param createdBy JWT {@code sub} of the enqueuing administrator
   * @return the persisted apply job
   * @throws NotFoundException if no job has the given id
   * @throws BadRequestException if the referenced job is not a finished preview, or its uploaded
   *     catalog is no longer available
   * @throws BusinessConflictException if an APPLY of this preview is being created, waits or runs
   */
  @Transactional
  @NotNull
  public P4kImportJob createApplyJob(
      @NotNull UUID previewJobId, @NotNull P4kApplyChoices choices, @NotNull UUID createdBy) {
    P4kImportJob preview =
        Entities.require(
            jobRepository.findById(previewJobId),
            () -> "P4K import job " + previewJobId + " was not found.");
    if (preview.getKind() != P4kImportJobKind.PREVIEW) {
      throw new BadRequestException("Only a preview job can be applied.");
    }
    if (preview.getStatus() != P4kImportJobStatus.SUCCEEDED) {
      throw new BadRequestException("The preview has not finished successfully yet.");
    }
    if (jobRepository.claim(previewJobId).isEmpty()
        || jobRepository.existsByPreviewJobIdAndStatusIn(previewJobId, ACTIVE)) {
      throw new BusinessConflictException("An APPLY of this preview already waits or runs.");
    }

    P4kImportJob job = new P4kImportJob();
    job.setKind(P4kImportJobKind.APPLY);
    job.setStatus(P4kImportJobStatus.PENDING);
    choices.applyTo(job);
    job.setSourceFilename(preview.getSourceFilename());
    job.setFileSizeBytes(preview.getFileSizeBytes());
    job.setPreviewJobId(previewJobId);
    job.setCreatedBy(createdBy);
    jobRepository.save(job);

    if (payloadRepository.copyPayload(job.getId(), previewJobId) == 0) {
      throw new BadRequestException(
          "The uploaded catalog for this preview is no longer available; upload it again.");
    }
    return job;
  }

  /**
   * Returns the most recent import jobs (newest first) for the admin job list.
   *
   * @return up to 50 jobs, newest first
   */
  @Transactional(readOnly = true)
  @NotNull
  public List<P4kImportJob> recentJobs() {
    return jobRepository.findTop50ByOrderByCreatedAtDesc();
  }

  /**
   * Fetches a single import job by id.
   *
   * @param jobId the job id
   * @return the job
   * @throws NotFoundException if no job has the given id
   */
  @Transactional(readOnly = true)
  @NotNull
  public P4kImportJob getJob(@NotNull UUID jobId) {
    return Entities.require(
        jobRepository.findById(jobId), () -> "P4K import job " + jobId + " was not found.");
  }

  /**
   * Looks up a job the pruning may have removed.
   *
   * @param jobId the job id
   * @return the job, if it is still stored
   */
  @Transactional(readOnly = true)
  @NotNull
  public Optional<P4kImportJob> findJob(@NotNull UUID jobId) {
    return jobRepository.findById(jobId);
  }

  /**
   * Loads the stored upload bytes for a job, for the worker to parse.
   *
   * @param jobId the job id
   * @return the uploaded catalog bytes
   * @throws IllegalStateException if the payload row is missing (pruned mid-run)
   */
  @Transactional(readOnly = true)
  @NotNull
  public byte[] loadPayload(@NotNull UUID jobId) {
    return payloadRepository
        .findById(jobId)
        .map(P4kImportJobPayload::getContent)
        .orElseThrow(
            () -> new IllegalStateException("Payload missing for P4K import job " + jobId));
  }

  /**
   * Stores the change report a preview computed beside its upload (REQ-P4K-015); it expires with
   * the job.
   *
   * @param jobId the preview job
   * @param report the encoded report
   * @throws IllegalStateException if the payload row is missing (pruned mid-run)
   */
  @Transactional
  public void storePreviewReport(@NotNull UUID jobId, byte @NotNull [] report) {
    if (payloadRepository.storePreviewReport(jobId, report) == 0) {
      throw new IllegalStateException("Payload missing for P4K import job " + jobId);
    }
  }

  /**
   * Loads the change report a preview stored, without the upload beside it.
   *
   * @param jobId the preview job
   * @return the encoded report, empty when the job has none or is gone
   */
  @Transactional(readOnly = true)
  @NotNull
  public Optional<byte[]> loadPreviewReport(@NotNull UUID jobId) {
    return payloadRepository.findPreviewReport(jobId);
  }

  /**
   * Advances a job to {@link P4kImportJobStatus#RUNNING RUNNING} and stamps {@code started_at}.
   *
   * @param jobId the job id
   */
  @Transactional
  public void markRunning(@NotNull UUID jobId) {
    P4kImportJob job = requireJob(jobId);
    job.setStatus(P4kImportJobStatus.RUNNING);
    job.setStartedAt(Instant.now());
  }

  /**
   * Advances a job to {@link P4kImportJobStatus#SUCCEEDED SUCCEEDED}, storing the serialized result
   * and stamping {@code finished_at}.
   *
   * @param jobId the job id
   * @param resultJson the serialized {@code P4kImportResultDto}
   */
  @Transactional
  public void markSucceeded(@NotNull UUID jobId, @NotNull String resultJson) {
    P4kImportJob job = requireJob(jobId);
    job.setStatus(P4kImportJobStatus.SUCCEEDED);
    job.setResultJson(resultJson);
    job.setFinishedAt(Instant.now());
    recordTerminalOutcome(job, MetricNames.OUTCOME_SUCCEEDED);
  }

  /**
   * Advances a job to {@link P4kImportJobStatus#FAILED FAILED} for a known reason and stamps {@code
   * finished_at}.
   *
   * @param jobId the job id
   * @param reason the reason
   */
  @Transactional
  public void markFailed(@NotNull UUID jobId, @NotNull P4kImportFailure reason) {
    fail(requireJob(jobId), reason, null);
  }

  /**
   * Advances a job to {@link P4kImportJobStatus#FAILED FAILED} for any other reason and stamps
   * {@code finished_at}.
   *
   * @param jobId the job id
   * @param message the message of the failure
   */
  @Transactional
  public void markFailed(@NotNull UUID jobId, @NotNull String message) {
    fail(requireJob(jobId), null, message);
  }

  /**
   * Ends a job as failed.
   *
   * @param job the managed job
   * @param reason the known reason, or {@code null}
   * @param message the message of a failure without a known reason, or {@code null}
   */
  private void fail(
      @NotNull P4kImportJob job, @Nullable P4kImportFailure reason, @Nullable String message) {
    job.setStatus(P4kImportJobStatus.FAILED);
    job.setFailureReason(reason);
    job.setErrorMessage(message);
    job.setFinishedAt(Instant.now());
    recordTerminalOutcome(job, MetricNames.OUTCOME_FAILED);
  }

  /**
   * Deletes a job's stored upload, reclaiming the bytes once they are no longer needed (an APPLY
   * run is terminal), without loading them. A no-op when the payload is already gone.
   *
   * @param jobId the job id
   */
  @Transactional
  public void deletePayload(@NotNull UUID jobId) {
    payloadRepository.deleteByJobId(jobId);
  }

  /**
   * Prunes jobs (and, by {@code ON DELETE CASCADE}, their payloads) older than the retention
   * window. Called after every run so the table (especially the multi-MB payloads) stays bounded.
   *
   * @return the number of job rows deleted
   */
  @Transactional
  public int pruneOldJobs() {
    return jobRepository.deleteByCreatedAtBefore(Instant.now().minus(RETENTION));
  }

  /**
   * Reconciles jobs left {@link P4kImportJobStatus#PENDING PENDING} / {@link
   * P4kImportJobStatus#RUNNING RUNNING} by a backend restart to {@link P4kImportJobStatus#FAILED
   * FAILED}. The single-thread import executor does not survive a restart, so such a job can never
   * make progress; flipping it lets the admin see it failed instead of a spinner that never
   * resolves. An interrupted APPLY may have committed already ({@link P4kImportJobDto#applied()}).
   * Runs once on {@link ApplicationReadyEvent}.
   */
  @Transactional
  @EventListener(ApplicationReadyEvent.class)
  public void failOrphanedJobs() {
    List<P4kImportJob> orphans = jobRepository.findByStatusIn(ACTIVE);
    if (orphans.isEmpty()) {
      return;
    }
    orphans.forEach(job -> fail(job, P4kImportFailure.INTERRUPTED, null));
    log.warn("Reconciled {} orphaned P4K import job(s) to FAILED on startup.", orphans.size());
  }

  /**
   * Loads a managed job that is expected to exist (it was created and committed before the worker
   * started); a miss means it was pruned mid-run, which is a programming/infra error rather than a
   * client 404.
   *
   * @param jobId the job id
   * @return the managed job
   */
  @NotNull
  private P4kImportJob requireJob(@NotNull UUID jobId) {
    return jobRepository
        .findById(jobId)
        .orElseThrow(
            () -> new IllegalStateException("P4K import job " + jobId + " vanished mid-run."));
  }

  /**
   * Increments {@code basetool_p4k_import_jobs_total} for a job that reached a terminal state,
   * tagged by {@code outcome} and job {@code kind}, and tells the open admin dashboards.
   *
   * @param job the job that reached its terminal state (source of the bounded {@code kind} tag)
   * @param outcome {@link MetricNames#OUTCOME_SUCCEEDED} or {@link MetricNames#OUTCOME_FAILED}
   */
  private void recordTerminalOutcome(@NotNull P4kImportJob job, @NotNull String outcome) {
    meterRegistry
        .counter(
            CatalogueMetricNames.P4K_IMPORT_JOBS,
            MetricNames.TAG_OUTCOME,
            outcome,
            MetricNames.TAG_KIND,
            job.getKind().name())
        .increment();
    adminDashboardLiveSync.syncStatusChanged();
  }

  /**
   * Trims a display filename to non-blank and at most {@link #MAX_FILENAME_LENGTH} characters.
   *
   * @param filename the raw filename, or {@code null}
   * @return the trimmed filename, or {@code null} when blank
   */
  @Contract("null -> null")
  @Nullable
  private static String trimFilename(@Nullable String filename) {
    if (filename == null) {
      return null;
    }
    String trimmed = filename.trim();
    if (trimmed.isEmpty()) {
      return null;
    }
    return trimmed.length() > MAX_FILENAME_LENGTH
        ? trimmed.substring(0, MAX_FILENAME_LENGTH)
        : trimmed;
  }
}
