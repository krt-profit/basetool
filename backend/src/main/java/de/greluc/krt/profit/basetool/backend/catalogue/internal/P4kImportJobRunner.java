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
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJob;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbProperties;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbSync;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.platform.api.AsyncConfig;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.scheduling.annotation.Async;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/**
 * Runs an enqueued {@link de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJob} on the
 * single-thread {@code @Async} import executor, delegating every state change and the
 * parse-and-reconcile work to the transactional {@link P4kImportJobService} and {@link
 * P4kImportService}.
 *
 * <p>An APPLY holds the {@link SyncCoordinator} lock that the Wiki and UEX syncs share, is timed in
 * {@code basetool_p4k_apply_duration_seconds}, and after its commit settles what it left for the
 * loaners ({@link P4kLoanerSettlement}); PREVIEW writes nothing and takes no lock.
 *
 * <p>Each run marks the job {@code RUNNING}, reconciles in a separate transaction, then marks it
 * {@code SUCCEEDED} or {@code FAILED}; a failure to record that terminal state is logged and never
 * turns a committed APPLY into a failed one. Afterwards an APPLY reclaims its payload and every run
 * prunes the job history; housekeeping failures are only logged.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class P4kImportJobRunner {

  /** The holder name an APPLY shows in the {@link SyncCoordinator} wait and skip log lines. */
  static final String APPLY_LOCK_LABEL = "P4K APPLY";

  private final P4kImportJobService jobService;
  private final P4kImportService importService;
  private final P4kPreviewReportCodec reportCodec;
  private final P4kCatalogueChange catalogueChange;
  private final P4kImportResultCodec resultCodec;
  private final AuthHelperService authHelperService;
  private final SyncCoordinator syncCoordinator;
  private final CatalogueAdminLiveSync adminLiveSync;
  private final P4kLoanerSettlement loanerSettlement;
  private final P4kApplyMetrics applyMetrics;
  private final ScmdbSync scmdbSync;
  private final ScmdbProperties scmdbProperties;

  /**
   * Executes one import job asynchronously on the {@code importExecutor}. Never throws: every
   * failure is recorded on the job as {@link
   * de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobStatus#FAILED FAILED}.
   *
   * @param jobId the (already-committed) job to run; an APPLY job carries the admin's choices
   * @param kind whether to preview or apply
   * @param admin the authentication of the administrator who enqueued the job; the run acts under
   *     it, so its audit events name that administrator
   */
  @Async(AsyncConfig.IMPORT_EXECUTOR)
  public void run(
      @NotNull UUID jobId, @NotNull P4kImportJobKind kind, @NotNull Authentication admin) {
    authHelperService.runAs(admin, () -> execute(jobId, kind));
  }

  /**
   * Runs one import job on the current thread; never throws.
   *
   * @param jobId the (already-committed) job to run
   * @param kind whether to preview or apply
   */
  private void execute(@NotNull UUID jobId, @NotNull P4kImportJobKind kind) {
    log.info("P4K import job {} ({}) starting.", jobId, kind);
    boolean appliedMasterData = false;
    try {
      P4kImportResultDto result = work(jobId, kind);
      appliedMasterData = kind == P4kImportJobKind.APPLY;
      settle(
          jobId,
          kind,
          () -> jobService.markSucceeded(jobId, resultCodec.encode(result)),
          "succeeded");
    } catch (P4kImportRefusedException e) {
      log.warn("P4K import job {} ({}) refused: {}", jobId, kind, e.getMessage());
      settle(jobId, kind, () -> jobService.markFailed(jobId, e.getReason()), "failed");
    } catch (BadRequestException e) {
      log.warn("P4K import job {} ({}) failed: {}", jobId, kind, e.getMessage());
      settle(jobId, kind, () -> jobService.markFailed(jobId, describe(e)), "failed");
    } catch (Exception e) {
      log.warn("P4K import job {} ({}) failed", jobId, kind, e);
      settle(jobId, kind, () -> jobService.markFailed(jobId, describe(e)), "failed");
    } finally {
      if (kind == P4kImportJobKind.APPLY) {
        if (appliedMasterData) {
          safely(catalogueChange::announce, "evict P4K-synced caches and publish catalogue change");
          safely(adminLiveSync::applied, "publish starmap and shop link change");
        }
        safely(() -> jobService.deletePayload(jobId), "delete payload");
      }
      safely(jobService::pruneOldJobs, "prune old jobs");
    }
  }

  /**
   * Marks the job {@code RUNNING} and does its work: an APPLY under the lock, a preview with its
   * report stored on the job.
   *
   * @param jobId the job
   * @param kind whether to preview or apply
   * @return the run's result
   */
  @NotNull
  private P4kImportResultDto work(@NotNull UUID jobId, @NotNull P4kImportJobKind kind) {
    jobService.markRunning(jobId);
    byte[] bytes = jobService.loadPayload(jobId);
    if (kind == P4kImportJobKind.APPLY) {
      P4kImportJob job = jobService.getJob(jobId);
      return applyExclusively(
          bytes,
          new P4kImportService.P4kApplyRequest(
              jobId, job.getCreatedBy(), P4kApplyChoices.of(job), previewOf(job)));
    }
    P4kImportService.P4kPreview preview = importService.previewImport(bytes);
    jobService.storePreviewReport(
        jobId, reportCodec.encode(preview.changes().stream().map(P4kImportChangeDto::of).toList()));
    return preview.result();
  }

  /**
   * Reads the result of the preview an APPLY job applies, and logs when the job's mass-guard box
   * has no effect without it.
   *
   * @param job the APPLY job
   * @return the result, or {@code null} when the preview is gone or its result cannot be read
   */
  @Nullable
  private P4kImportResultDto previewOf(@NotNull P4kImportJob job) {
    UUID previewJobId = job.getPreviewJobId();
    P4kImportResultDto preview =
        previewJobId == null
            ? null
            : jobService
                .findJob(previewJobId)
                .map(found -> resultCodec.decode(found.getResultJson()))
                .orElse(null);
    if (preview == null && job.isOverrideMassGuard()) {
      log.warn(
          "P4K import job {}: the result of preview {} cannot be read, so the mass-guard box"
              + " releases nothing.",
          job.getId(),
          previewJobId);
    }
    return preview;
  }

  /**
   * Records the job's terminal state. A failure to record it is logged and goes no further: the
   * run's outcome stands (an APPLY that committed is never relabelled as failed), and the job stays
   * {@code RUNNING} until the next startup fails it, which the stuck-job alert reports.
   *
   * @param jobId the job
   * @param kind the job's kind
   * @param mark records the terminal state
   * @param outcome {@code succeeded} or {@code failed}, for the log lines
   */
  private void settle(
      @NotNull UUID jobId,
      @NotNull P4kImportJobKind kind,
      @NotNull Runnable mark,
      @NotNull String outcome) {
    try {
      mark.run();
      log.info("P4K import job {} ({}) {}.", jobId, kind, outcome);
    } catch (RuntimeException e) {
      log.error(
          "P4K import job {} ({}) {} but could not be marked so; it stays RUNNING.",
          jobId,
          kind,
          outcome,
          e);
    }
  }

  /**
   * Applies the catalogue under the {@link SyncCoordinator} lock, so an APPLY never runs beside a
   * Wiki or UEX sync and its duplicate merges, after reading scmdb's list for its build outside the
   * APPLY's transaction (REQ-P4K-097), then settles the concept marks and loaners the committed
   * APPLY left, still under that lock ({@link P4kLoanerSettlement}), against the catalogue's loaner
   * snapshot read right before the APPLY. A failed settlement does not fail the APPLY.
   *
   * @param bytes the payload
   * @param request the APPLY parameters
   * @return the result of the APPLY
   * @throws P4kImportRefusedException if a sync held the lock past the coordinator's wait cap
   */
  @NotNull
  private P4kImportResultDto applyExclusively(
      byte @NotNull [] bytes, @NotNull P4kImportService.P4kApplyRequest request) {
    AtomicReference<P4kImportResultDto> applied = new AtomicReference<>();
    boolean ran =
        syncCoordinator.runExclusively(
            APPLY_LOCK_LABEL,
            () -> {
              readScmdb(bytes);
              LoanerCatalogueSnapshot before = loanerSettlement.beforeApply();
              P4kImportResultDto result = timedApply(bytes, request);
              applied.set(result);
              P4kImportResultDto.Build build = result.build();
              loanerSettlement.afterApply(
                  Objects.requireNonNull(result.runId()),
                  build == null ? null : build.version(),
                  before);
            });
    P4kImportResultDto result = applied.get();
    if (!ran || result == null) {
      throw new P4kImportRefusedException(
          P4kImportFailure.CATALOGUE_LOCKED,
          "a Wiki or UEX sync held the catalogue lock past the wait limit");
    }
    return result;
  }

  /**
   * Reads scmdb's set for the upload's build before the APPLY's transaction (REQ-P4K-097); an
   * unreadable head or a failed read leaves the applied set and lets the APPLY run.
   *
   * @param bytes the payload
   */
  private void readScmdb(byte @NotNull [] bytes) {
    if (!scmdbProperties.readBeforeApply()) {
      return;
    }
    Long changeNumber = importService.buildChangeNumber(bytes);
    if (changeNumber != null) {
      scmdbSync.readForBuild(changeNumber);
    }
  }

  /**
   * Runs the APPLY's transaction and times it from its start to its commit or rollback.
   *
   * @param bytes the payload
   * @param request the APPLY parameters
   * @return the committed APPLY's result
   */
  @NotNull
  private P4kImportResultDto timedApply(
      byte @NotNull [] bytes, @NotNull P4kImportService.P4kApplyRequest request) {
    long start = System.nanoTime();
    try {
      P4kImportResultDto result = importService.applyImport(bytes, request);
      applyMetrics.recordApply(System.nanoTime() - start, true);
      return result;
    } catch (RuntimeException e) {
      applyMetrics.recordApply(System.nanoTime() - start, false);
      throw e;
    }
  }

  /**
   * Renders a concise failure reason for the job row: a {@link BadRequestException} carries a
   * user-meaningful message (empty / invalid catalog), anything else is summarized by its type so
   * no stacktrace or internal detail leaks into the stored message.
   *
   * @param e the caught failure
   * @return the message to store on the job
   */
  @NotNull
  private String describe(@NotNull Exception e) {
    String message = e.getMessage();
    if (e instanceof BadRequestException && message != null) {
      return message;
    }
    String simple = e.getClass().getSimpleName();
    return e.getMessage() == null ? simple : simple + ": " + e.getMessage();
  }

  /**
   * Runs a housekeeping action, swallowing (but logging) any failure so post-run cleanup can never
   * flip an otherwise-successful import into an error.
   *
   * @param action the cleanup action
   * @param what a short label for the log line
   */
  private void safely(@NotNull Runnable action, @NotNull String what) {
    try {
      action.run();
    } catch (RuntimeException e) {
      log.warn("P4K import housekeeping ({}) failed: {}", what, e.getMessage());
    }
  }
}
