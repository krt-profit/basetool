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
import de.greluc.krt.profit.basetool.backend.livesync.api.AdminDashboardLiveSync;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.IntSupplier;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.boot.context.event.ApplicationStartedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Persists an independent start and finish around each catalogue application attempt and logs a
 * partially applied attempt with the counters that made it partial.
 */
@Slf4j
@Service
public class SyncRunService {

  private final ExternalSyncRunRepository repository;
  private final SyncRunProgress progress;
  private final MeterRegistry registry;
  private final AdminDashboardLiveSync liveSync;
  private final CatalogueLiveSync catalogueLiveSync;
  private final AuditRecorder auditRecorder;
  private final TransactionTemplate transaction;
  private final ConcurrentHashMap<RunKey, AtomicLong> active = new ConcurrentHashMap<>();
  private final ConcurrentHashMap<RunKey, AtomicLong> lastComplete = new ConcurrentHashMap<>();
  private final ConcurrentHashMap<RunKey, AtomicLong> started = new ConcurrentHashMap<>();
  private final ConcurrentHashMap<StatusKey, AtomicLong> statuses = new ConcurrentHashMap<>();
  private boolean startupRecovered;

  /**
   * Creates short independent transactions for recording the attempt lifecycle.
   *
   * @param repository durable attempt storage
   * @param progress calling-thread counters
   * @param registry bounded outcome and freshness metrics
   * @param liveSync notifies connected administration dashboards
   * @param catalogueLiveSync notifies member catalogue views after committed source writes
   * @param auditRecorder records the {@code CATALOGUE} summary of each finished run
   * @param transactionManager application transaction manager
   */
  public SyncRunService(
      ExternalSyncRunRepository repository,
      SyncRunProgress progress,
      MeterRegistry registry,
      AdminDashboardLiveSync liveSync,
      CatalogueLiveSync catalogueLiveSync,
      AuditRecorder auditRecorder,
      @NotNull PlatformTransactionManager transactionManager) {
    this.repository = repository;
    this.progress = progress;
    this.registry = registry;
    this.liveSync = liveSync;
    this.catalogueLiveSync = catalogueLiveSync;
    this.auditRecorder = auditRecorder;
    transaction = new TransactionTemplate(transactionManager);
    transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
  }

  /** Recovers interrupted attempts and metric state once before recording new attempts. */
  @EventListener(ApplicationStartedEvent.class)
  public synchronized void recoverInterruptedAttempts() {
    if (startupRecovered) {
      return;
    }
    transaction.executeWithoutResult(_ -> {
      int recovered =
          repository.failInterruptedAttempts(SyncRunStatus.RUNNING, SyncRunStatus.FAILED);
      if (recovered > 0) {
        liveSync.syncStatusChanged();
      }
      for (ExternalSyncRun run : repository.findLatestAttempts()) {
        RunKey key = new RunKey(run.getSourceSystem(), run.getAggregate());
        publishStatus(key, run.getStatus());
        active
            .computeIfAbsent(
                key, value -> gauge(value, CatalogueMetricNames.CATALOGUE_ATTEMPT_ACTIVE))
            .set(0);
        started
            .computeIfAbsent(
                key, value -> gauge(value, CatalogueMetricNames.CATALOGUE_ATTEMPT_STARTED))
            .set(run.getStartedAt().getEpochSecond());
      }
      for (ExternalSyncRun run : repository.findLatestCompleteAttempts()) {
        Instant completed = run.getFinishedAt();
        if (completed != null) {
          RunKey key = new RunKey(run.getSourceSystem(), run.getAggregate());
          lastComplete
              .computeIfAbsent(
                  key, value -> gauge(value, CatalogueMetricNames.CATALOGUE_ATTEMPT_LAST_COMPLETE))
              .set(completed.getEpochSecond());
        }
      }
    });
    startupRecovered = true;
  }

  /**
   * Records a source slice even when it produces no anomaly events or aborts before writing.
   *
   * @param source the upstream system
   * @param aggregate independently applied catalogue slice
   * @param gameVersion frozen source build, absent for unversioned feeds
   * @param task source fetch and application, returning its processed row count
   * @return the application outcome and the task's count
   */
  @NotNull
  public Result run(
      SyncSourceSystem source,
      SyncAggregate aggregate,
      @Nullable String gameVersion,
      @NotNull IntSupplier task) {
    recoverInterruptedAttempts();
    UUID id = UUID.randomUUID();
    final SyncRunProgress.Snapshot snapshot = progress.begin(id);
    RunKey key = new RunKey(source, aggregate);
    AtomicLong running =
        active.computeIfAbsent(
            key, value -> gauge(value, CatalogueMetricNames.CATALOGUE_ATTEMPT_ACTIVE));
    running.set(1);
    started
        .computeIfAbsent(key, value -> gauge(value, CatalogueMetricNames.CATALOGUE_ATTEMPT_STARTED))
        .set(Instant.now().getEpochSecond());
    publishStatus(key, SyncRunStatus.RUNNING);
    try {
      transaction.executeWithoutResult(_ -> {
        ExternalSyncRun run = new ExternalSyncRun();
        run.setId(id);
        run.setSourceSystem(source);
        run.setAggregate(aggregate);
        run.setGameVersion(gameVersion);
        run.setStartedAt(Instant.now());
        run.setStatus(SyncRunStatus.RUNNING);
        run.setSweepOutcome(SyncSweepOutcome.NOT_REQUIRED);
        repository.saveAndFlush(run);
        liveSync.syncStatusChanged();
      });
      int count;
      try {
        count = task.getAsInt();
      } catch (RuntimeException | Error failure) {
        if (snapshot.getFailed() == 0) {
          progress.failed(1);
        }
        finish(id, key, snapshot, SyncRunStatus.FAILED);
        throw failure;
      }
      SyncRunStatus status = snapshot.status();
      finish(id, key, snapshot, status);
      return new Result(count, status);
    } finally {
      running.set(0);
      progress.end();
    }
  }

  /**
   * Attaches the resolved source build to the already started attempt.
   *
   * @param gameVersion immutable upstream build selected for this source sweep
   */
  public void recordGameVersion(String gameVersion) {
    SyncRunProgress.Snapshot snapshot = progress.active();
    if (snapshot == null) {
      throw new IllegalStateException("A source build requires an active catalogue attempt");
    }
    transaction.executeWithoutResult(_ -> {
      ExternalSyncRun run = repository.findById(snapshot.getRunId()).orElseThrow();
      run.setGameVersion(gameVersion);
      repository.save(run);
    });
  }

  /**
   * Tells the open pages what a run that changed something wrote: a source sweep its catalogues, a
   * UEX sweep the map objects too, the price run its prices, and the jump-point run the connections
   * of the starmap.
   *
   * @param key the run's source and aggregate
   */
  private void announce(RunKey key) {
    switch (key.aggregate()) {
      case JUMP_POINT -> catalogueLiveSync.starmapChanged();
      case COMMODITY_PRICE -> catalogueLiveSync.announceAfterCommit();
      case CATALOGUE -> {
        if (key.source() == SyncSourceSystem.UEX) {
          catalogueLiveSync.announceWithStarmapAfterCommit();
        } else {
          catalogueLiveSync.announceAfterCommit();
        }
      }
      default -> {}
    }
  }

  private void finish(
      UUID id, RunKey key, SyncRunProgress.Snapshot snapshot, SyncRunStatus status) {
    Instant finishedAt = Instant.now();
    transaction.executeWithoutResult(_ -> {
      ExternalSyncRun run = repository.findById(id).orElseThrow();
      run.setFinishedAt(finishedAt);
      run.setStatus(status);
      run.setFetched(snapshot.getFetched());
      run.setValid(snapshot.getValid());
      run.setApplied(snapshot.getApplied());
      run.setSkipped(snapshot.getSkipped());
      run.setFailed(snapshot.getFailed());
      run.setCensusComplete(snapshot.isFetchObserved() && snapshot.isCensusComplete());
      run.setSweepOutcome(snapshot.getSweepOutcome());
      repository.save(run);
      recordSummary(run);
      liveSync.syncStatusChanged();
      if (snapshot.getApplied() > 0) {
        announce(key);
      }
    });
    registry
        .counter(
            CatalogueMetricNames.CATALOGUE_ATTEMPTS,
            CatalogueMetricNames.TAG_SOURCE,
            key.source().name(),
            CatalogueMetricNames.TAG_AGGREGATE,
            key.aggregate().name(),
            MetricNames.TAG_STATUS,
            status.name())
        .increment();
    publishStatus(key, status);
    if (status == SyncRunStatus.PARTIAL) {
      logPartial(key, snapshot);
    }
    if (status == SyncRunStatus.SUCCESS || status == SyncRunStatus.UNCHANGED) {
      lastComplete
          .computeIfAbsent(
              key, value -> gauge(value, CatalogueMetricNames.CATALOGUE_ATTEMPT_LAST_COMPLETE))
          .set(finishedAt.getEpochSecond());
    }
  }

  /**
   * Records the run's {@code CATALOGUE} audit summary in the transaction that finishes it, so the
   * event exists exactly when the run's outcome and counts are committed (REQ-AUDIT-001). The
   * scheduled syncs run without an authentication, so the actor is {@code system}.
   *
   * @param run the finished run
   */
  private void recordSummary(@NotNull ExternalSyncRun run) {
    AuditDetails details =
        AuditDetails.of("source", run.getSourceSystem())
            .with("aggregate", run.getAggregate())
            .with("status", run.getStatus())
            .with("fetched", run.getFetched())
            .with("applied", run.getApplied())
            .with("skipped", run.getSkipped())
            .with("failed", run.getFailed())
            .with("sweep", run.getSweepOutcome());
    String job = run.getAggregate().getJob();
    auditRecorder.record(
        CatalogueAuditEventType.CATALOGUE_SYNC_RUN_FINISHED,
        run.getId(),
        run.getSourceSystem().name() + " " + run.getAggregate().name(),
        null,
        job == null ? details : details.with("job", job));
  }

  /**
   * Logs which counter made an attempt partial: failed operations, a census an identity or
   * validation conflict invalidated, or a skipped absence sweep. The records behind a conflict are
   * in the run's sync report.
   *
   * @param key the attempt's source and slice
   * @param snapshot the attempt's final counters
   */
  private static void logPartial(@NotNull RunKey key, @NotNull SyncRunProgress.Snapshot snapshot) {
    log.warn(
        "Catalogue attempt {} {} applied partially: fetched={}, valid={}, applied={}, skipped={},"
            + " failed={}, censusComplete={}, sweep={}",
        key.source(),
        key.aggregate(),
        snapshot.getFetched(),
        snapshot.getValid(),
        snapshot.getApplied(),
        snapshot.getSkipped(),
        snapshot.getFailed(),
        snapshot.isCensusComplete(),
        snapshot.getSweepOutcome());
  }

  private void publishStatus(RunKey key, SyncRunStatus currentStatus) {
    for (SyncRunStatus status : SyncRunStatus.values()) {
      StatusKey statusKey = new StatusKey(key, status);
      AtomicLong value =
          statuses.computeIfAbsent(
              statusKey,
              entry -> {
                AtomicLong level = new AtomicLong();
                Gauge.builder(
                        CatalogueMetricNames.CATALOGUE_ATTEMPT_STATUS,
                        level,
                        AtomicLong::doubleValue)
                    .tag(CatalogueMetricNames.TAG_SOURCE, entry.run().source().name())
                    .tag(CatalogueMetricNames.TAG_AGGREGATE, entry.run().aggregate().name())
                    .tag(MetricNames.TAG_STATUS, entry.status().name())
                    .register(registry);
                return level;
              });
      value.set(status == currentStatus ? 1 : 0);
    }
  }

  private AtomicLong gauge(RunKey key, String name) {
    AtomicLong value = new AtomicLong();
    Gauge.builder(name, value, AtomicLong::doubleValue)
        .tag(CatalogueMetricNames.TAG_SOURCE, key.source().name())
        .tag(CatalogueMetricNames.TAG_AGGREGATE, key.aggregate().name())
        .register(registry);
    return value;
  }

  /**
   * Processed row count and whether the independently committed attempt was complete.
   *
   * @param count the source writer's reported count
   * @param status durable attempt outcome
   */
  public record Result(int count, SyncRunStatus status) {
    /**
     * Reports whether this attempt fully applied or reused its requested source snapshot.
     *
     * @return whether no known partial application remains
     */
    public boolean complete() {
      return status == SyncRunStatus.SUCCESS || status == SyncRunStatus.UNCHANGED;
    }

    /**
     * Fails the calling job when the attempt applied its slice only in part.
     *
     * @param aggregate the slice named in the failure
     * @throws IllegalStateException when the attempt is not {@link #complete()}
     */
    public void requireComplete(@NotNull SyncAggregate aggregate) {
      if (!complete()) {
        throw new IllegalStateException(
            "The sync did not completely apply a catalogue slice: " + aggregate + "=" + status);
      }
    }
  }

  /** Bounded metric identity shared by one source and catalogue slice. */
  private record RunKey(SyncSourceSystem source, SyncAggregate aggregate) {}

  /** Bounded state-gauge identity for one catalogue slice. */
  private record StatusKey(RunKey run, SyncRunStatus status) {}
}
