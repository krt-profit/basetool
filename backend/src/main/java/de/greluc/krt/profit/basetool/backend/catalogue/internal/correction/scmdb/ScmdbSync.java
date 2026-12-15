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

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.CatalogueAdminLiveSync;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kImportRun;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kImportRunRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncCoordinator;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.platform.api.ScheduledJob;
import de.greluc.krt.profit.basetool.backend.platform.api.TaskMetrics;
import jakarta.annotation.PostConstruct;
import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads scmdb's correction set for the LIVE build (REQ-P4K-097): before each APPLY, inside its
 * lock, and on a curator's trigger. A read stores the file scmdb lists for the build as the applied
 * set; when scmdb lists no file for the build, or the read fails, the applied set stays and the
 * state records since when it is not the build's. A read never fails the APPLY.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScmdbSync {

  /** The holder name a curator's read shows in the {@link SyncCoordinator} log lines. */
  static final String LOCK_LABEL = "scmdb read";

  private final ScmdbDataClient client;
  private final ScmdbStateRepository stateRepository;
  private final P4kImportRunRepository runRepository;
  private final SyncCoordinator syncCoordinator;
  private final TaskMetrics taskMetrics;
  private final AuditRecorder auditRecorder;
  private final CatalogueAdminLiveSync adminLiveSync;
  private final ObjectProvider<ScmdbSync> self;

  /** Registers the job's outcome counters at zero, so the first failed read is visible. */
  @PostConstruct
  void registerMetrics() {
    taskMetrics.registerOutcomes(ScheduledJob.SCMDB_SYNC);
  }

  /**
   * Reads the set of a build; the caller holds the {@link SyncCoordinator} lock.
   *
   * @param changeNumber the P4 change number of the build being applied
   * @return how the read ended; {@link ScmdbOutcome#FAILED} when it failed in any way, and a
   *     failure to store the result counts as a failed {@code scmdb_sync} run
   */
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  @NotNull
  public ScmdbOutcome readForBuild(long changeNumber) {
    AtomicReference<ScmdbOutcome> outcome = new AtomicReference<>(ScmdbOutcome.FAILED);
    taskMetrics.record(ScheduledJob.SCMDB_SYNC, () -> outcome.set(read(changeNumber)));
    return Objects.requireNonNull(outcome.get());
  }

  /**
   * Reads the set of the last applied build on a curator's trigger.
   *
   * @return how the read ended
   * @throws BadRequestException when no P4K import has been applied
   * @throws BusinessConflictException when an import or sync holds the lock
   */
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  @NotNull
  public ScmdbOutcome readNow() {
    long changeNumber =
        runRepository
            .findFirstByOrderByAppliedAtDesc()
            .map(P4kImportRun::getChangeNumber)
            .orElseThrow(
                () -> new BadRequestException("No P4K import has been applied, so no build."));
    AtomicReference<ScmdbOutcome> outcome = new AtomicReference<>();
    if (!syncCoordinator.tryRunExclusively(
        LOCK_LABEL, () -> outcome.set(readForBuild(changeNumber)))) {
      throw new BusinessConflictException(
          "A P4K import or a Wiki or UEX sync is running; read scmdb once it has finished.");
    }
    return Objects.requireNonNull(outcome.get());
  }

  /**
   * Fetches the build's set and stores the result.
   *
   * @param changeNumber the build's P4 change number
   * @return how the read ended
   */
  @NotNull
  private ScmdbOutcome read(long changeNumber) {
    ScmdbSet set = null;
    ScmdbOutcome fetched;
    try {
      ScmdbVersion version = client.latestLive();
      if (version == null || version.changeNumber() != changeNumber) {
        fetched = ScmdbOutcome.NO_FILE_FOR_BUILD;
      } else {
        set = client.issues(version);
        fetched = ScmdbOutcome.READ;
      }
    } catch (ScmdbReadException e) {
      log.warn("The scmdb read for change {} failed: {}", changeNumber, e.getMessage());
      fetched = ScmdbOutcome.FAILED;
    }
    return self.getObject().store(changeNumber, set, fetched);
  }

  /**
   * Stores a read's result, audits it and announces it to the open P4K import pages after the
   * commit; only {@link #read} calls it.
   *
   * @param changeNumber the build's P4 change number
   * @param set the fetched set, {@code null} when none was fetched
   * @param fetched how the fetch ended
   * @return how the read ended: {@link ScmdbOutcome#UNCHANGED} for a set equal to the applied one
   */
  @Transactional
  @NotNull
  public ScmdbOutcome store(
      long changeNumber, @Nullable ScmdbSet set, @NotNull ScmdbOutcome fetched) {
    ScmdbState state = stateRepository.findByChannel(ScmdbState.LIVE).orElseGet(ScmdbState::new);
    Instant now = Instant.now();
    ScmdbOutcome outcome = fetched;
    if (set != null) {
      if (set.version().text().equals(state.getSetVersion())
          && set.json().equals(state.getSetJson())) {
        outcome = ScmdbOutcome.UNCHANGED;
      } else {
        state.apply(set, now);
      }
    }
    state.attempted(changeNumber, outcome, now);
    ScmdbState saved = stateRepository.saveAndFlush(state);
    auditRecorder.record(
        CatalogueAuditEventType.CATALOGUE_SCMDB_READ,
        saved.getId(),
        saved.getSetVersion(),
        null,
        AuditDetails.of("outcome", outcome.name())
            .with("buildChangeNumber", changeNumber)
            .with("setChangeNumber", saved.getSetChangeNumber())
            .with("blueprintRecords", saved.getBlueprintRecords())
            .with("blueprintPools", saved.getBlueprintPools())
            .with("entities", saved.getEntities())
            .with("contracts", saved.getContracts()));
    adminLiveSync.scmdbChanged();
    return outcome;
  }
}
