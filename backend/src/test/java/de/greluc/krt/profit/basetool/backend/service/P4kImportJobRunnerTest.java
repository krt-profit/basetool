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

package de.greluc.krt.profit.basetool.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportFailure;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJob;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.CatalogueAdminLiveSync;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.CatalogueLiveSync;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ConceptShipGrants;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.LoanerCatalogueSnapshot;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MasterDataCacheEvictionService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kApplyChoices;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kApplyMetrics;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kCatalogueChange;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kImportJobRunner;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kImportJobService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kImportResultCodec;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kImportResultDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kImportService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kLoanerSettlement;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kPreviewReportCodec;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncCoordinator;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbOutcome;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbProperties;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbSync;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.access.hierarchicalroles.RoleHierarchyImpl;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import tools.jackson.databind.json.JsonMapper;

/**
 * Unit tests for {@link P4kImportJobRunner} with mocked {@link P4kImportJobService} and {@link
 * P4kImportService} and a real {@link JsonMapper}: run order, payload reclaim for APPLY but not
 * PREVIEW, failures recorded rather than thrown, and housekeeping never masking the outcome.
 */
@ExtendWith(MockitoExtension.class)
class P4kImportJobRunnerTest {

  private static final long SYNC_WAIT_MILLIS = 100;

  private static final P4kImportResultCodec RESULT_CODEC =
      new P4kImportResultCodec(JsonMapper.builder().build());

  @Mock private P4kImportJobService jobService;
  @Mock private P4kImportService importService;
  @Mock private MasterDataCacheEvictionService cacheEvictionService;
  @Mock private LiveSyncPublisher catalogueUpdates;
  @Mock private CatalogueAdminLiveSync adminLiveSync;
  @Mock private P4kLoanerSettlement loanerSettlement;
  @Mock private ScmdbSync scmdbSync;
  @Mock private ApplicationEventPublisher events;

  private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();

  private final AuthHelperService authHelperService = new AuthHelperService(roleHierarchy());

  /** A real coordinator whose short wait cap lets a blocked APPLY give up quickly. */
  private final SyncCoordinator syncCoordinator = new SyncCoordinator(SYNC_WAIT_MILLIS);

  private P4kImportJobRunner runner;

  /** The P4 change number of the build the scmdb tests apply. */
  private static final long SCMDB_BUILD = 13_220_821L;

  /** The administrator who enqueued every job of these tests. */
  private static final Authentication ADMIN =
      new TestingAuthenticationToken("p4k-admin", null, "ROLE_ADMIN");

  /**
   * A role hierarchy without implications; these tests check no role.
   *
   * @return the hierarchy
   */
  private static RoleHierarchy roleHierarchy() {
    return RoleHierarchyImpl.fromHierarchy("");
  }

  @BeforeEach
  void setUp() {
    runner = runner(true);
  }

  /**
   * Builds the runner under test.
   *
   * @param readScmdbBeforeApply whether an APPLY reads scmdb's list first
   * @return the runner
   */
  private P4kImportJobRunner runner(boolean readScmdbBeforeApply) {
    return new P4kImportJobRunner(
        jobService,
        importService,
        new P4kPreviewReportCodec(JsonMapper.builder().build()),
        new P4kCatalogueChange(
            cacheEvictionService, new CatalogueLiveSync(catalogueUpdates), events),
        RESULT_CODEC,
        authHelperService,
        syncCoordinator,
        adminLiveSync,
        loanerSettlement,
        new P4kApplyMetrics(meterRegistry),
        scmdbSync,
        new ScmdbProperties(readScmdbBeforeApply));
  }

  @Test
  void run_apply_readsScmdbsListForItsBuild_beforeTheApply_underTheSyncLock() {
    UUID id = UUID.randomUUID();
    byte[] bytes = "{}".getBytes(StandardCharsets.UTF_8);
    when(jobService.loadPayload(id)).thenReturn(bytes);
    stubAdmin(id, false);
    when(importService.buildChangeNumber(bytes)).thenReturn(SCMDB_BUILD);
    AtomicBoolean syncCouldRun = new AtomicBoolean(true);
    doAnswer(
            _ -> {
              syncCouldRun.set(
                  onOtherThread(() -> syncCoordinator.runExclusively("UEX", () -> {})));
              return ScmdbOutcome.READ;
            })
        .when(scmdbSync)
        .readForBuild(SCMDB_BUILD);
    when(importService.applyImport(eq(bytes), any(P4kImportService.P4kApplyRequest.class)))
        .thenReturn(someResult());

    runner.run(id, P4kImportJobKind.APPLY, ADMIN);

    InOrder order = inOrder(scmdbSync, importService);
    order.verify(scmdbSync).readForBuild(SCMDB_BUILD);
    order.verify(importService).applyImport(eq(bytes), any(P4kImportService.P4kApplyRequest.class));
    assertThat(syncCouldRun).as("a sync could not run during the scmdb read").isFalse();
  }

  @Test
  void run_apply_withTheReadSwitchedOff_readsNoScmdbList() {
    UUID id = UUID.randomUUID();
    byte[] bytes = "{}".getBytes(StandardCharsets.UTF_8);
    when(jobService.loadPayload(id)).thenReturn(bytes);
    stubAdmin(id, false);
    when(importService.applyImport(eq(bytes), any(P4kImportService.P4kApplyRequest.class)))
        .thenReturn(someResult());

    runner(false).run(id, P4kImportJobKind.APPLY, ADMIN);

    verifyNoInteractions(scmdbSync);
    verify(importService, never()).buildChangeNumber(bytes);
    verify(jobService).markSucceeded(eq(id), anyString());
  }

  @Test
  void run_apply_settlesAfterItsCommit_againstTheGrantsBeforeIt_underTheSyncLock() {
    UUID id = UUID.randomUUID();
    byte[] bytes = "{}".getBytes(StandardCharsets.UTF_8);
    when(jobService.loadPayload(id)).thenReturn(bytes);
    stubAdmin(id, false);
    P4kImportResultDto result = someResult();
    when(importService.applyImport(eq(bytes), any(P4kImportService.P4kApplyRequest.class)))
        .thenReturn(result);
    LoanerCatalogueSnapshot before =
        new LoanerCatalogueSnapshot(
            new ConceptShipGrants(Map.of(UUID.randomUUID(), Set.of())), Map.of());
    when(loanerSettlement.beforeApply()).thenReturn(before);
    AtomicBoolean syncCouldRun = new AtomicBoolean(true);
    doAnswer(
            _ -> {
              syncCouldRun.set(
                  onOtherThread(() -> syncCoordinator.runExclusively("UEX", () -> {})));
              return null;
            })
        .when(loanerSettlement)
        .afterApply(result.runId(), null, before);

    runner.run(id, P4kImportJobKind.APPLY, ADMIN);

    InOrder order = inOrder(importService, loanerSettlement, jobService);
    order.verify(loanerSettlement).beforeApply();
    order.verify(importService).applyImport(eq(bytes), any(P4kImportService.P4kApplyRequest.class));
    order.verify(loanerSettlement).afterApply(result.runId(), null, before);
    order.verify(jobService).markSucceeded(eq(id), anyString());
    assertThat(syncCouldRun).as("a sync could not run during the settlement").isFalse();
    assertThat(applyTimer(MetricNames.OUTCOME_SUCCEEDED).count()).isEqualTo(1);
  }

  @Test
  void run_apply_thatFails_isTimedAsFailed_andSettlesNothing() {
    UUID id = UUID.randomUUID();
    byte[] bytes = "{}".getBytes(StandardCharsets.UTF_8);
    when(jobService.loadPayload(id)).thenReturn(bytes);
    stubAdmin(id, false);
    when(importService.applyImport(eq(bytes), any(P4kImportService.P4kApplyRequest.class)))
        .thenThrow(new IllegalStateException("deadlock detected"));

    runner.run(id, P4kImportJobKind.APPLY, ADMIN);

    verify(jobService).markFailed(eq(id), contains("deadlock detected"));
    verify(loanerSettlement, never()).afterApply(any(), any(), any());
    assertThat(applyTimer(MetricNames.OUTCOME_FAILED).count()).isEqualTo(1);
    assertThat(applyTimer(MetricNames.OUTCOME_SUCCEEDED).count()).isZero();
  }

  /**
   * Reads one outcome series of the APPLY timer.
   *
   * @param outcome the outcome label
   * @return the timer
   */
  private Timer applyTimer(String outcome) {
    return meterRegistry
        .get(CatalogueMetricNames.P4K_APPLY_DURATION)
        .tag(MetricNames.TAG_OUTCOME, outcome)
        .timer();
  }

  @Test
  void run_apply_holdsTheSyncLockWhileApplying() {
    UUID id = UUID.randomUUID();
    byte[] bytes = "{}".getBytes(StandardCharsets.UTF_8);
    when(jobService.loadPayload(id)).thenReturn(bytes);
    stubAdmin(id, false);
    AtomicBoolean syncCouldRun = new AtomicBoolean(true);
    when(importService.applyImport(eq(bytes), any(P4kImportService.P4kApplyRequest.class)))
        .thenAnswer(_ -> {
          syncCouldRun.set(onOtherThread(() -> syncCoordinator.runExclusively("UEX", () -> {})));
          return someResult();
        });

    runner.run(id, P4kImportJobKind.APPLY, ADMIN);

    assertThat(syncCouldRun).isFalse();
    verify(jobService).markSucceeded(eq(id), anyString());
  }

  @Test
  void run_apply_failsWithoutApplyingWhileASyncHoldsTheLock() throws Exception {
    UUID id = UUID.randomUUID();
    when(jobService.loadPayload(id)).thenReturn("{}".getBytes(StandardCharsets.UTF_8));
    stubAdmin(id, false);

    whileASyncHoldsTheLock(() -> runner.run(id, P4kImportJobKind.APPLY, ADMIN));

    verify(importService, never()).applyImport(any(), any());
    verify(jobService).markFailed(id, P4kImportFailure.CATALOGUE_LOCKED);
    verify(cacheEvictionService, never()).evictP4kSyncedMasterData();
  }

  @Test
  void run_preview_takesNoSyncLock() throws Exception {
    UUID id = UUID.randomUUID();
    byte[] bytes = "{}".getBytes(StandardCharsets.UTF_8);
    when(jobService.loadPayload(id)).thenReturn(bytes);
    when(importService.previewImport(bytes)).thenReturn(somePreview());

    whileASyncHoldsTheLock(() -> runner.run(id, P4kImportJobKind.PREVIEW, ADMIN));

    verify(jobService).markSucceeded(eq(id), anyString());
  }

  /**
   * Runs {@code action} while another thread holds the sync lock as a Wiki sync would.
   *
   * @param action the action to run on this thread
   * @throws Exception if the holder thread fails or is interrupted
   */
  private void whileASyncHoldsTheLock(Runnable action) throws Exception {
    CountDownLatch held = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    try (ExecutorService holder = Executors.newSingleThreadExecutor()) {
      Future<Boolean> sync =
          holder.submit(() ->
              syncCoordinator.runExclusively(
                  "SC Wiki",
                  () -> {
                    held.countDown();
                    awaitQuietly(release);
                  }));
      assertThat(held.await(5, TimeUnit.SECONDS)).isTrue();
      try {
        action.run();
      } finally {
        release.countDown();
      }
      assertThat(sync.get(5, TimeUnit.SECONDS)).isTrue();
    }
  }

  private static boolean onOtherThread(Callable<Boolean> task) {
    try (ExecutorService other = Executors.newSingleThreadExecutor()) {
      return other.submit(task).get(5, TimeUnit.SECONDS);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  private static void awaitQuietly(CountDownLatch latch) {
    try {
      assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }

  private static P4kImportResultDto someResult() {
    P4kImportResultDto.Counts zero = new P4kImportResultDto.Counts(null, 0, 0, 0, 0, 0, 0, 0);
    return new P4kImportResultDto(
        true,
        true,
        null,
        zero,
        zero,
        zero,
        zero,
        zero,
        zero,
        zero,
        zero,
        zero,
        zero,
        zero,
        zero,
        zero,
        zero,
        zero,
        zero,
        zero,
        zero,
        zero,
        zero,
        zero,
        0,
        UUID.randomUUID(),
        List.of(),
        5,
        List.of(),
        null,
        null);
  }

  private static P4kImportService.P4kPreview somePreview() {
    return new P4kImportService.P4kPreview(someResult(), List.of());
  }

  private UUID stubAdmin(UUID jobId, boolean createItemsAndShips) {
    UUID admin = UUID.randomUUID();
    P4kImportJob job = new P4kImportJob();
    job.setCreatedBy(admin);
    job.setCreateItemsAndShips(createItemsAndShips);
    when(jobService.getJob(jobId)).thenReturn(job);
    return admin;
  }

  @Test
  void run_preview_marksRunningThenPreviewsThenSucceeds_keepingPayload() {
    UUID id = UUID.randomUUID();
    byte[] bytes = "{}".getBytes(StandardCharsets.UTF_8);
    when(jobService.loadPayload(id)).thenReturn(bytes);
    when(importService.previewImport(bytes)).thenReturn(somePreview());

    runner.run(id, P4kImportJobKind.PREVIEW, ADMIN);

    InOrder order = inOrder(jobService, importService);
    order.verify(jobService).markRunning(id);
    order.verify(importService).previewImport(bytes);
    order.verify(jobService).storePreviewReport(eq(id), any());
    order.verify(jobService).markSucceeded(eq(id), anyString());
    verify(importService, never()).applyImport(any(), any());
    verify(jobService, never()).deletePayload(any());
    verify(jobService, never()).markFailed(any(), anyString());
    verify(jobService).pruneOldJobs();
    verify(cacheEvictionService, never()).evictP4kSyncedMasterData();
  }

  @Test
  void run_apply_appliesThenSucceeds_andReclaimsPayload() {
    UUID id = UUID.randomUUID();
    byte[] bytes = "{}".getBytes(StandardCharsets.UTF_8);
    when(jobService.loadPayload(id)).thenReturn(bytes);
    UUID admin = stubAdmin(id, true);
    P4kImportService.P4kApplyRequest request =
        new P4kImportService.P4kApplyRequest(
            id, admin, new P4kApplyChoices(true, false, false), null);
    when(importService.applyImport(bytes, request)).thenReturn(someResult());

    runner.run(id, P4kImportJobKind.APPLY, ADMIN);

    verify(importService).applyImport(bytes, request);
    verify(importService, never()).previewImport(any());
    verify(jobService).markSucceeded(eq(id), anyString());
    verify(jobService).deletePayload(id);
    verify(jobService).pruneOldJobs();
    verify(cacheEvictionService).evictP4kSyncedMasterData();
    verify(adminLiveSync).applied();
  }

  @Test
  void run_apply_handsOverTheResultOfItsPreview() {
    UUID id = UUID.randomUUID();
    byte[] bytes = "{}".getBytes(StandardCharsets.UTF_8);
    when(jobService.loadPayload(id)).thenReturn(bytes);
    P4kImportResultDto shown = someResult();
    P4kImportJob preview = new P4kImportJob();
    preview.setResultJson(RESULT_CODEC.encode(shown));
    UUID previewId = UUID.randomUUID();
    when(jobService.findJob(previewId)).thenReturn(Optional.of(preview));
    P4kImportJob job = new P4kImportJob();
    job.setCreatedBy(UUID.randomUUID());
    job.setOverrideMassGuard(true);
    job.setPreviewJobId(previewId);
    when(jobService.getJob(id)).thenReturn(job);
    P4kImportService.P4kApplyRequest request =
        new P4kImportService.P4kApplyRequest(
            id, job.getCreatedBy(), new P4kApplyChoices(false, true, false), shown);
    when(importService.applyImport(bytes, request)).thenReturn(someResult());

    runner.run(id, P4kImportJobKind.APPLY, ADMIN);

    verify(importService).applyImport(bytes, request);
    verify(jobService).markSucceeded(eq(id), anyString());
  }

  @Test
  void run_apply_warnsWhenTheMassGuardBoxHasNoReadablePreview() {
    P4kImportJob job = new P4kImportJob();
    job.setCreatedBy(UUID.randomUUID());
    job.setPreviewJobId(UUID.randomUUID());
    when(jobService.loadPayload(any())).thenReturn("{}".getBytes(StandardCharsets.UTF_8));
    when(jobService.getJob(any())).thenReturn(job);
    when(importService.applyImport(any(), any())).thenReturn(someResult());
    Logger logger = (Logger) LoggerFactory.getLogger(P4kImportJobRunner.class);
    ListAppender<ILoggingEvent> lines = new ListAppender<>();
    lines.start();
    logger.addAppender(lines);
    try {
      runner.run(UUID.randomUUID(), P4kImportJobKind.APPLY, ADMIN);
      assertThat(lines.list).noneMatch(line -> line.getLevel() == Level.WARN);
      job.setOverrideMassGuard(true);
      runner.run(UUID.randomUUID(), P4kImportJobKind.APPLY, ADMIN);
    } finally {
      logger.detachAppender(lines);
    }

    assertThat(lines.list)
        .filteredOn(line -> line.getLevel() == Level.WARN)
        .singleElement()
        .satisfies(line ->
            assertThat(line.getFormattedMessage())
                .contains("mass-guard box releases nothing", job.getPreviewJobId().toString()));
  }

  @Test
  void run_apply_whoseSuccessCannotBeRecorded_isNeverMarkedFailed_andStillAnnounced() {
    UUID id = UUID.randomUUID();
    byte[] bytes = "{}".getBytes(StandardCharsets.UTF_8);
    when(jobService.loadPayload(id)).thenReturn(bytes);
    UUID admin = stubAdmin(id, false);
    when(importService.applyImport(
            bytes,
            new P4kImportService.P4kApplyRequest(
                id, admin, new P4kApplyChoices(false, false, false), null)))
        .thenReturn(someResult());
    doThrow(new IllegalStateException("database gone"))
        .when(jobService)
        .markSucceeded(eq(id), anyString());

    assertDoesNotThrow(() -> runner.run(id, P4kImportJobKind.APPLY, ADMIN));

    verify(jobService, never()).markFailed(any(), anyString());
    verify(cacheEvictionService).evictP4kSyncedMasterData();
    verify(jobService).deletePayload(id);
  }

  @Test
  void run_whoseFailureCannotBeRecorded_doesNotThrow_andStillHousekeeps() {
    UUID id = UUID.randomUUID();
    when(jobService.loadPayload(id)).thenThrow(new IllegalStateException("payload gone"));
    doThrow(new IllegalStateException("database gone"))
        .when(jobService)
        .markFailed(eq(id), anyString());

    assertDoesNotThrow(() -> runner.run(id, P4kImportJobKind.PREVIEW, ADMIN));

    verify(jobService).pruneOldJobs();
  }

  @Test
  void run_apply_actsUnderTheEnqueuingAdmin_andRestoresTheThreadAfterwards() {
    UUID id = UUID.randomUUID();
    byte[] bytes = "{}".getBytes(StandardCharsets.UTF_8);
    when(jobService.loadPayload(id)).thenReturn(bytes);
    UUID admin = stubAdmin(id, false);
    AtomicReference<Authentication> actingAs = new AtomicReference<>();
    when(importService.applyImport(
            bytes,
            new P4kImportService.P4kApplyRequest(
                id, admin, new P4kApplyChoices(false, false, false), null)))
        .thenAnswer(_ -> {
          actingAs.set(authHelperService.currentAuthentication().orElse(null));
          return someResult();
        });

    runner.run(id, P4kImportJobKind.APPLY, ADMIN);

    assertThat(actingAs.get()).isSameAs(ADMIN);
    assertThat(authHelperService.currentAuthentication()).isEmpty();
  }

  @Test
  void run_applyFailure_recordsFailed_andDoesNotEvictCaches() {
    UUID id = UUID.randomUUID();
    byte[] bytes = "{}".getBytes(StandardCharsets.UTF_8);
    when(jobService.loadPayload(id)).thenReturn(bytes);
    UUID admin = stubAdmin(id, false);
    when(importService.applyImport(
            bytes,
            new P4kImportService.P4kApplyRequest(
                id, admin, new P4kApplyChoices(false, false, false), null)))
        .thenThrow(new BadRequestException("empty catalog"));

    runner.run(id, P4kImportJobKind.APPLY, ADMIN);

    verify(jobService).markFailed(id, "empty catalog");
    verify(jobService).deletePayload(id);
    verify(cacheEvictionService, never()).evictP4kSyncedMasterData();
  }

  @Test
  void run_failure_recordsFailedWithMessage_andStillPrunes() {
    UUID id = UUID.randomUUID();
    byte[] bytes = "{ bad".getBytes(StandardCharsets.UTF_8);
    when(jobService.loadPayload(id)).thenReturn(bytes);
    when(importService.previewImport(bytes)).thenThrow(new BadRequestException("not valid JSON"));

    runner.run(id, P4kImportJobKind.PREVIEW, ADMIN);

    verify(jobService).markFailed(id, "not valid JSON");
    verify(jobService, never()).markSucceeded(any(), anyString());
    verify(jobService).pruneOldJobs();
  }

  @Test
  void run_housekeepingFailure_doesNotPropagate() {
    UUID id = UUID.randomUUID();
    byte[] bytes = "{}".getBytes(StandardCharsets.UTF_8);
    when(jobService.loadPayload(id)).thenReturn(bytes);
    when(importService.previewImport(bytes)).thenReturn(somePreview());
    doThrow(new RuntimeException("db down")).when(jobService).pruneOldJobs();

    assertDoesNotThrow(() -> runner.run(id, P4kImportJobKind.PREVIEW, ADMIN));
    verify(jobService).markSucceeded(eq(id), anyString());
  }

  @Test
  void applyPublishesCatalogueChangeAfterTheApplyReturned() {
    UUID job = UUID.randomUUID();
    byte[] bytes = "{}".getBytes(StandardCharsets.UTF_8);
    var zero = new P4kImportResultDto.Counts(null, 0, 0, 0, 0, 0, 0, 0);
    var enriched = new P4kImportResultDto.Counts(null, 1, 1, 0, 0, 0, 0, 0);
    var result =
        new P4kImportResultDto(
            false, false, null, zero, enriched, zero, zero, zero, zero, zero, zero, zero, zero,
            zero, zero, zero, zero, zero, zero, zero, zero, zero, zero, zero, 0, job, List.of(), 5,
            List.of(), null, null);
    when(jobService.loadPayload(job)).thenReturn(bytes);
    stubAdmin(job, false);
    when(importService.applyImport(eq(bytes), any(P4kImportService.P4kApplyRequest.class)))
        .thenReturn(result);

    runner.run(job, P4kImportJobKind.APPLY, ADMIN);

    InOrder order = inOrder(importService, catalogueUpdates);
    order.verify(importService).applyImport(eq(bytes), any(P4kImportService.P4kApplyRequest.class));
    order.verify(catalogueUpdates).publish(any(), eq(List.of("catalogue", "starmap")));
  }

  @Test
  void anApplyWithoutCreatedOrEnrichedRowsStillPublishesCatalogueChange() {
    UUID job = UUID.randomUUID();
    byte[] bytes = "{}".getBytes(StandardCharsets.UTF_8);
    when(jobService.loadPayload(job)).thenReturn(bytes);
    stubAdmin(job, false);
    when(importService.applyImport(eq(bytes), any(P4kImportService.P4kApplyRequest.class)))
        .thenReturn(someResult());

    runner.run(job, P4kImportJobKind.APPLY, ADMIN);

    verify(catalogueUpdates)
        .publish(
            LiveSyncTopic.global(LiveSyncTopicClass.CATALOGUE), List.of("catalogue", "starmap"));
  }

  @Test
  void aFailedApplyPublishesNoCatalogueChange() {
    UUID job = UUID.randomUUID();
    byte[] bytes = "{}".getBytes(StandardCharsets.UTF_8);
    when(jobService.loadPayload(job)).thenReturn(bytes);
    stubAdmin(job, false);
    when(importService.applyImport(eq(bytes), any(P4kImportService.P4kApplyRequest.class)))
        .thenThrow(new IllegalStateException("boom"));

    runner.run(job, P4kImportJobKind.APPLY, ADMIN);

    verifyNoInteractions(catalogueUpdates);
  }
}
