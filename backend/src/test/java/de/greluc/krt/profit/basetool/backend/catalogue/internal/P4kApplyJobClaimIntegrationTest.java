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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportFailure;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJob;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobStatus;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A preview has at most one APPLY that waits or runs (REQ-P4K-122), also while the first one is
 * still being created: the transaction copies the stored upload, which may outlast the page's
 * request.
 */
@SpringBootTest
class P4kApplyJobClaimIntegrationTest {

  private static final P4kApplyChoices CHOICES = new P4kApplyChoices(false, false, false);

  /** How long a refused second request may take while the first one holds the preview. */
  private static final long PROMPT_SECONDS = 20;

  @Autowired private P4kImportJobService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportJobPayloadRepository payloadRepository;
  @Autowired private TransactionTemplate transactions;

  private UUID preview;

  @BeforeEach
  void savePreview() {
    P4kImportJob job = new P4kImportJob();
    job.setKind(P4kImportJobKind.PREVIEW);
    job.setStatus(P4kImportJobStatus.SUCCEEDED);
    job.setCreatedBy(P4kImportRuns.ADMIN);
    preview = jobRepository.save(job).getId();
    P4kImportJobPayload payload = new P4kImportJobPayload();
    payload.setJobId(preview);
    payload.setContent(new byte[] {1});
    payloadRepository.save(payload);
  }

  @AfterEach
  void deleteJobs() {
    jobRepository.deleteAll(
        jobRepository.findAll().stream()
            .filter(job -> preview.equals(job.getPreviewJobId()) || preview.equals(job.getId()))
            .toList());
  }

  @Test
  void aSecondApply_whileTheFirstIsBeingCreated_isRefusedAtOnce() {
    transactions.executeWithoutResult(_ -> {
      apply();
      assertThatThrownBy(() ->
              CompletableFuture.supplyAsync(this::apply)
                  .orTimeout(PROMPT_SECONDS, TimeUnit.SECONDS)
                  .join())
          .isInstanceOf(CompletionException.class)
          .hasCauseInstanceOf(BusinessConflictException.class);
    });

    assertThat(applies()).isEqualTo(1);
  }

  @Test
  void aSecondApply_isRefusedWhileTheFirstWaitsOrRuns_andAdmittedOnceItEnded() {
    UUID first = apply();
    assertThatThrownBy(this::apply).isInstanceOf(BusinessConflictException.class);
    service.markRunning(first);
    assertThatThrownBy(this::apply).isInstanceOf(BusinessConflictException.class);

    service.markFailed(first, P4kImportFailure.CATALOGUE_LOCKED);

    assertThat(apply()).isNotEqualTo(first);
    assertThat(applies()).isEqualTo(2);
  }

  @NotNull
  private UUID apply() {
    return service.createApplyJob(preview, CHOICES, P4kImportRuns.ADMIN).getId();
  }

  private long applies() {
    return jobRepository.findAll().stream()
        .filter(job -> preview.equals(job.getPreviewJobId()))
        .count();
  }
}
