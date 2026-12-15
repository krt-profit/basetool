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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.CatalogueAdminLiveSync;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kImportRun;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kImportRunRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncCoordinator;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import de.greluc.krt.profit.basetool.backend.platform.api.ScheduledJob;
import de.greluc.krt.profit.basetool.backend.platform.api.TaskMetrics;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

/**
 * Reads scmdb's set for a build, stores it as the applied set only when scmdb lists the build's
 * file, keeps the applied set otherwise, and audits every read (REQ-P4K-097).
 */
@ExtendWith(MockitoExtension.class)
class ScmdbSyncTest {

  private static final Instant EARLIER = Instant.parse("2000-01-01T00:00:00Z");
  private static final String REPUBLISHED_JSON =
      "{\"entities\": {\"9c4d5e6f-3a7b-4c8d-8e9f-1a2b3c4d5e6f\": {\"expected\": null}}}";

  @Mock private ScmdbDataClient client;
  @Mock private ScmdbStateRepository stateRepository;
  @Mock private P4kImportRunRepository runRepository;
  @Mock private AuditRecorder auditRecorder;
  @Mock private CatalogueAdminLiveSync adminLiveSync;

  private final SimpleMeterRegistry metrics = new SimpleMeterRegistry();
  private final SyncCoordinator coordinator = new SyncCoordinator(1_000);
  private final AtomicReference<ScmdbState> stored = new AtomicReference<>();
  private ScmdbSync sync;

  @BeforeEach
  void setUp() {
    StaticListableBeanFactory beans = new StaticListableBeanFactory();
    sync =
        new ScmdbSync(
            client,
            stateRepository,
            runRepository,
            coordinator,
            new TaskMetrics(metrics),
            auditRecorder,
            adminLiveSync,
            beans.getBeanProvider(ScmdbSync.class));
    beans.addBean("scmdbSync", sync);
  }

  @Test
  void theFileOfTheBuild_isReadAndStoredAsTheAppliedSet_andAudited() {
    keepStateInMemory();
    ScmdbSet set = ScmdbTestSets.set(ScmdbTestSets.LIVE_TEXT, ScmdbTestSets.ISSUES_JSON);
    when(client.latestLive()).thenReturn(set.version());
    when(client.issues(set.version())).thenReturn(set);

    ScmdbOutcome outcome = sync.readForBuild(ScmdbTestSets.LIVE_CHANGE);

    assertThat(outcome).isEqualTo(ScmdbOutcome.READ);
    ScmdbState state = stored.get();
    assertThat(state.getSetVersion()).isEqualTo(ScmdbTestSets.LIVE_TEXT);
    assertThat(state.getSetChangeNumber()).isEqualTo(ScmdbTestSets.LIVE_CHANGE);
    assertThat(state.getSetJson()).isEqualTo(ScmdbTestSets.ISSUES_JSON);
    assertThat(state.getEntities()).isEqualTo(3);
    assertThat(state.getBuildChangeNumber()).isEqualTo(ScmdbTestSets.LIVE_CHANGE);
    assertThat(state.getLastOutcome()).isEqualTo(ScmdbOutcome.READ);
    assertThat(state.getLastSuccessAt()).isNotNull();
    assertThat(state.getMismatchSince()).isNull();
    verify(auditRecorder)
        .record(
            eq(CatalogueAuditEventType.CATALOGUE_SCMDB_READ),
            isNull(),
            eq(ScmdbTestSets.LIVE_TEXT),
            isNull(),
            any());
    assertThat(auditDetails(1))
        .containsExactly(
            "outcome=READ buildChangeNumber=13220821 setChangeNumber=13220821"
                + " blueprintRecords=2 blueprintPools=1 entities=3 contracts=1");
    assertThat(jobRuns()).isEqualTo(1);
    verify(adminLiveSync).scmdbChanged();
  }

  @Test
  void theSameFileAgain_isUnchanged_andKeepsItsReadTime() {
    keepStateInMemory();
    ScmdbSet set = ScmdbTestSets.set(ScmdbTestSets.LIVE_TEXT, ScmdbTestSets.ISSUES_JSON);
    stored.set(applied(set));
    when(client.latestLive()).thenReturn(set.version());
    when(client.issues(set.version())).thenReturn(set);

    ScmdbOutcome outcome = sync.readForBuild(ScmdbTestSets.LIVE_CHANGE);

    assertThat(outcome).isEqualTo(ScmdbOutcome.UNCHANGED);
    assertThat(stored.get().getSetReadAt()).isEqualTo(EARLIER);
    assertThat(stored.get().getLastOutcome()).isEqualTo(ScmdbOutcome.UNCHANGED);
    assertThat(stored.get().getLastSuccessAt()).isAfter(EARLIER);
    assertThat(auditDetails(1)).singleElement().asString().startsWith("outcome=UNCHANGED ");
  }

  @Test
  void aRepublishedFileOfTheSameBuild_isReadAgain() {
    keepStateInMemory();
    stored.set(applied(ScmdbTestSets.set(ScmdbTestSets.LIVE_TEXT, ScmdbTestSets.ISSUES_JSON)));
    ScmdbSet republished = ScmdbTestSets.set(ScmdbTestSets.LIVE_TEXT, REPUBLISHED_JSON);
    when(client.latestLive()).thenReturn(republished.version());
    when(client.issues(republished.version())).thenReturn(republished);

    ScmdbOutcome outcome = sync.readForBuild(ScmdbTestSets.LIVE_CHANGE);

    assertThat(outcome).isEqualTo(ScmdbOutcome.READ);
    assertThat(stored.get().getSetJson()).isEqualTo(REPUBLISHED_JSON);
    assertThat(stored.get().getSetReadAt()).isAfter(EARLIER);
    assertThat(stored.get().getEntities()).isEqualTo(1);
    assertThat(stored.get().getBlueprintRecords()).isZero();
  }

  @Test
  void anIndexNamingAnotherBuild_keepsTheAppliedSet_andStartsTheMismatch() {
    keepStateInMemory();
    stored.set(applied(ScmdbTestSets.set(ScmdbTestSets.LIVE_TEXT, ScmdbTestSets.ISSUES_JSON)));
    when(client.latestLive()).thenReturn(ScmdbTestSets.version(ScmdbTestSets.LIVE_TEXT));

    ScmdbOutcome outcome = sync.readForBuild(ScmdbTestSets.NEXT_LIVE_CHANGE);

    assertThat(outcome).isEqualTo(ScmdbOutcome.NO_FILE_FOR_BUILD);
    verify(client, never()).issues(any());
    ScmdbState state = stored.get();
    assertThat(state.getSetVersion()).isEqualTo(ScmdbTestSets.LIVE_TEXT);
    assertThat(state.getSetJson()).isEqualTo(ScmdbTestSets.ISSUES_JSON);
    assertThat(state.getBuildChangeNumber()).isEqualTo(ScmdbTestSets.NEXT_LIVE_CHANGE);
    assertThat(state.getLastOutcome()).isEqualTo(ScmdbOutcome.NO_FILE_FOR_BUILD);
    assertThat(state.getMismatchSince()).isNotNull();
    assertThat(auditDetails(1))
        .singleElement()
        .asString()
        .startsWith("outcome=NO_FILE_FOR_BUILD buildChangeNumber=13300002 ")
        .contains(" setChangeNumber=13220821 ");
  }

  @Test
  void anIndexListingNoLiveFile_isNoFileForTheBuild() {
    keepStateInMemory();
    when(client.latestLive()).thenReturn(null);

    ScmdbOutcome outcome = sync.readForBuild(ScmdbTestSets.LIVE_CHANGE);

    assertThat(outcome).isEqualTo(ScmdbOutcome.NO_FILE_FOR_BUILD);
    verify(client, never()).issues(any());
    assertThat(stored.get().getSetVersion()).isNull();
    assertThat(stored.get().getMismatchSince()).isNotNull();
  }

  @Test
  void aFailedIndexRead_keepsTheAppliedSetAndTheLastSuccess() {
    keepStateInMemory();
    stored.set(applied(ScmdbTestSets.set(ScmdbTestSets.LIVE_TEXT, ScmdbTestSets.ISSUES_JSON)));
    when(client.latestLive()).thenThrow(new ScmdbReadException("unreachable", null));

    ScmdbOutcome outcome = sync.readForBuild(ScmdbTestSets.LIVE_CHANGE);

    assertThat(outcome).isEqualTo(ScmdbOutcome.FAILED);
    ScmdbState state = stored.get();
    assertThat(state.getSetVersion()).isEqualTo(ScmdbTestSets.LIVE_TEXT);
    assertThat(state.getLastOutcome()).isEqualTo(ScmdbOutcome.FAILED);
    assertThat(state.getLastSuccessAt()).isEqualTo(EARLIER);
    assertThat(state.getLastAttemptAt()).isAfter(EARLIER);
    assertThat(auditDetails(1)).singleElement().asString().startsWith("outcome=FAILED ");
  }

  @Test
  void aFailedFileRead_keepsTheAppliedSet() {
    keepStateInMemory();
    stored.set(applied(ScmdbTestSets.set(ScmdbTestSets.LIVE_TEXT, ScmdbTestSets.ISSUES_JSON)));
    ScmdbVersion next = ScmdbTestSets.version(ScmdbTestSets.NEXT_LIVE_TEXT);
    when(client.latestLive()).thenReturn(next);
    when(client.issues(next)).thenThrow(new ScmdbReadException("undecodable", null));

    ScmdbOutcome outcome = sync.readForBuild(ScmdbTestSets.NEXT_LIVE_CHANGE);

    assertThat(outcome).isEqualTo(ScmdbOutcome.FAILED);
    assertThat(stored.get().getSetVersion()).isEqualTo(ScmdbTestSets.LIVE_TEXT);
    assertThat(stored.get().getLastSuccessAt()).isEqualTo(EARLIER);
    assertThat(stored.get().getMismatchSince()).isNotNull();
  }

  @Test
  void aCuratorsRead_readsTheSetOfTheLastAppliedBuild() {
    keepStateInMemory();
    when(runRepository.findFirstByOrderByAppliedAtDesc())
        .thenReturn(Optional.of(run(ScmdbTestSets.LIVE_CHANGE)));
    ScmdbSet set = ScmdbTestSets.set(ScmdbTestSets.LIVE_TEXT, ScmdbTestSets.ISSUES_JSON);
    when(client.latestLive()).thenReturn(set.version());
    when(client.issues(set.version())).thenReturn(set);

    ScmdbOutcome outcome = sync.readNow();

    assertThat(outcome).isEqualTo(ScmdbOutcome.READ);
    assertThat(stored.get().getSetVersion()).isEqualTo(ScmdbTestSets.LIVE_TEXT);
  }

  @Test
  void aCuratorsReadBeforeAnyApply_isRefused() {
    when(runRepository.findFirstByOrderByAppliedAtDesc()).thenReturn(Optional.empty());

    assertThatThrownBy(() -> sync.readNow()).isInstanceOf(BadRequestException.class);
    verifyNoInteractions(client, stateRepository, auditRecorder);
  }

  @Test
  void aCuratorsReadWhileASyncHoldsTheLock_isAConflict() throws InterruptedException {
    when(runRepository.findFirstByOrderByAppliedAtDesc())
        .thenReturn(Optional.of(run(ScmdbTestSets.LIVE_CHANGE)));
    CountDownLatch holding = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    Thread holder =
        Thread.ofVirtual()
            .start(() ->
                coordinator.runExclusively(
                    "UEX",
                    () -> {
                      holding.countDown();
                      try {
                        release.await();
                      } catch (InterruptedException _) {
                        Thread.currentThread().interrupt();
                      }
                    }));
    holding.await();
    try {
      assertThatThrownBy(() -> sync.readNow()).isInstanceOf(BusinessConflictException.class);
    } finally {
      release.countDown();
      holder.join();
    }

    verifyNoInteractions(client, stateRepository, auditRecorder);
  }

  /** Lets the state repository hold one row in {@link #stored}. */
  private void keepStateInMemory() {
    when(stateRepository.findByChannel(ScmdbState.LIVE))
        .thenAnswer(_ -> Optional.ofNullable(stored.get()));
    when(stateRepository.saveAndFlush(any(ScmdbState.class)))
        .thenAnswer(invocation -> {
          ScmdbState state = invocation.getArgument(0);
          stored.set(state);
          return state;
        });
  }

  /**
   * Builds a state row whose applied set was read, and last succeeded, at {@link #EARLIER}.
   *
   * @param set the applied set
   * @return the row
   */
  private static ScmdbState applied(ScmdbSet set) {
    ScmdbState state = new ScmdbState();
    state.apply(set, EARLIER);
    state.attempted(set.version().changeNumber(), ScmdbOutcome.READ, EARLIER);
    return state;
  }

  /**
   * Builds an applied import run of a build.
   *
   * @param changeNumber the build's P4 change number
   * @return the run
   */
  private static P4kImportRun run(long changeNumber) {
    P4kImportRun run = new P4kImportRun();
    run.setChangeNumber(changeNumber);
    return run;
  }

  /**
   * Reads the details of the scmdb read audits, checking their event, subject and label.
   *
   * @param reads the number of reads audited
   * @return the details, oldest first
   */
  private List<String> auditDetails(int reads) {
    ArgumentCaptor<CharSequence> details = ArgumentCaptor.forClass(CharSequence.class);
    verify(auditRecorder, times(reads))
        .record(
            eq(CatalogueAuditEventType.CATALOGUE_SCMDB_READ),
            isNull(),
            any(),
            isNull(),
            details.capture());
    return details.getAllValues().stream().map(CharSequence::toString).toList();
  }

  /**
   * Counts the successful runs of the scmdb job.
   *
   * @return the count
   */
  private double jobRuns() {
    Counter counter =
        metrics
            .find(MetricNames.SCHEDULED_JOB_EXECUTIONS)
            .tag(MetricNames.TAG_JOB, ScheduledJob.SCMDB_SYNC.label())
            .tag(MetricNames.TAG_OUTCOME, MetricNames.OUTCOME_SUCCESS)
            .counter();
    return counter == null ? 0 : counter.count();
  }
}
