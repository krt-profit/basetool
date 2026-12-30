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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncCoordinator;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionAudit;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionReasons;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionSource;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The curator's side of the scmdb set (REQ-P4K-097, REQ-P4K-099): reads its state, triggers a read,
 * and disables and enables scmdb addresses. A disable lifts the address's live scmdb correction at
 * once; an enable lets the next APPLY make it again. Both are refused while an import or sync holds
 * the {@link SyncCoordinator} lock.
 */
@Service
@RequiredArgsConstructor
public class ScmdbService {

  /** The holder name a disable or enable shows in the {@link SyncCoordinator} log lines. */
  static final String LOCK_LABEL = "scmdb disable";

  private final ScmdbStateRepository stateRepository;
  private final ScmdbDisableRepository disableRepository;
  private final P4kCorrectionRepository correctionRepository;
  private final ScmdbSync sync;
  private final SyncCoordinator syncCoordinator;
  private final AuditRecorder auditRecorder;
  private final CatalogueAdminLiveSync adminLiveSync;
  private final ObjectProvider<ScmdbService> self;

  /**
   * Reads the state of the scmdb set, the live scmdb corrections and the disabled addresses.
   *
   * @return the state
   */
  @Transactional(readOnly = true)
  @NotNull
  public ScmdbStateDto state() {
    return ScmdbStateDto.of(
        stateRepository.findByChannel(ScmdbState.LIVE).orElse(null),
        correctionRepository.findBySourceAndLiftedAtIsNullOrderByCreatedAtAscIdAsc(
            P4kCorrectionSource.SCMDB),
        disableRepository.findAllByOrderByDisabledAtAscIdAsc());
  }

  /**
   * Reads scmdb's set for the last applied build now.
   *
   * @return the state after the read
   * @throws BadRequestException when no P4K import has been applied
   * @throws BusinessConflictException when an import or sync holds the lock
   */
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  @NotNull
  public ScmdbStateDto readNow() {
    sync.readNow();
    return self.getObject().state();
  }

  /**
   * Disables the address of a live scmdb correction and lifts the correction.
   *
   * @param request the correction, the version the curator saw and the reason
   * @param curatorId the curator
   * @return the disable
   * @throws BadRequestException when the correction is lifted or a curator's, or the reason spans
   *     lines
   * @throws BusinessConflictException when the address is disabled already, or an import or sync is
   *     running
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the version is
   *     stale
   */
  @Transactional(propagation = Propagation.SUPPORTS)
  @NotNull
  public ScmdbDisableDto disable(@NotNull ScmdbDisableRequest request, @NotNull UUID curatorId) {
    return locked(() -> self.getObject().disableWithinLock(request, curatorId));
  }

  /**
   * Disables an scmdb address; only {@link #disable} calls it, holding the lock.
   *
   * @param request the correction, the version the curator saw and the reason
   * @param curatorId the curator
   * @return the disable
   */
  @Transactional
  @NotNull
  public ScmdbDisableDto disableWithinLock(
      @NotNull ScmdbDisableRequest request, @NotNull UUID curatorId) {
    UUID id = request.correctionId();
    P4kCorrection correction =
        Entities.require(
            correctionRepository.findById(id), () -> "P4K correction " + id + " was not found.");
    OptimisticLock.checkRequired(
        correction.getVersion(), request.version(), P4kCorrection.class, id);
    if (correction.getSource() != P4kCorrectionSource.SCMDB || !correction.isLive()) {
      throw new BadRequestException("Only a live scmdb correction's address is disabled.");
    }
    final String reason = P4kCorrectionReasons.oneLine(request.reason());
    if (disableRepository.existsByKindAndRecordGuidAndFieldPath(
        correction.getKind(), correction.getRecordGuid(), correction.getFieldPath())) {
      throw new BusinessConflictException("The scmdb address is disabled already.");
    }
    Instant now = Instant.now();
    ScmdbDisable disable = new ScmdbDisable();
    disable.setKind(correction.getKind());
    disable.setRecordGuid(correction.getRecordGuid());
    disable.setFieldPath(correction.getFieldPath());
    disable.setListIndex(correction.getListIndex());
    disable.setExpectedValue(correction.getCorrectedValue());
    disable.setReason(reason);
    disable.setDisabledAt(now);
    final ScmdbDisable saved = disableRepository.saveAndFlush(disable);
    correction.setLiftedAt(now);
    correction.setLiftedBy(curatorId);
    correctionRepository.saveAndFlush(correction);
    auditRecorder.record(
        CatalogueAuditEventType.CATALOGUE_CORRECTION_LIFTED,
        correction.getId(),
        P4kCorrectionAudit.subject(correction),
        null,
        P4kCorrectionAudit.details(correction));
    audit(CatalogueAuditEventType.CATALOGUE_SCMDB_DISABLED, saved);
    adminLiveSync.scmdbChanged();
    adminLiveSync.markerChanged(correction);
    return ScmdbDisableDto.of(saved);
  }

  /**
   * Enables a disabled scmdb address: the next APPLY makes its scmdb correction again.
   *
   * @param id the disable
   * @param version the version the curator saw
   * @throws BusinessConflictException when an import or sync is running
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the version is
   *     stale
   */
  @Transactional(propagation = Propagation.SUPPORTS)
  public void enable(@NotNull UUID id, long version) {
    locked(() -> {
      self.getObject().enableWithinLock(id, version);
      return Boolean.TRUE;
    });
  }

  /**
   * Enables a disabled scmdb address; only {@link #enable} calls it, holding the lock.
   *
   * @param id the disable
   * @param version the version the curator saw
   */
  @Transactional
  public void enableWithinLock(@NotNull UUID id, long version) {
    ScmdbDisable disable =
        Entities.require(
            disableRepository.findById(id), () -> "scmdb disable " + id + " was not found.");
    OptimisticLock.checkRequired(disable.getVersion(), version, ScmdbDisable.class, id);
    disableRepository.delete(disable);
    disableRepository.flush();
    audit(CatalogueAuditEventType.CATALOGUE_SCMDB_ENABLED, disable);
    adminLiveSync.scmdbChanged();
  }

  /**
   * Audits a disable or enable: its address and the reason's length, never its text.
   *
   * @param type the event type
   * @param disable the disable
   */
  private void audit(@NotNull CatalogueAuditEventType type, @NotNull ScmdbDisable disable) {
    auditRecorder.record(
        type,
        disable.getId(),
        disable.getRecordGuid() + " " + disable.getFieldPath(),
        null,
        AuditDetails.of("kind", disable.getKind().name())
            .with("fieldPath", disable.getFieldPath())
            .with("reasonLength", P4kCorrectionAudit.length(disable.getReason())));
  }

  /**
   * Runs a write under the {@link SyncCoordinator} lock.
   *
   * @param write the write
   * @param <T> what the write returns
   * @return its result
   * @throws BusinessConflictException when an import or sync holds the lock
   */
  @NotNull
  private <T> T locked(@NotNull Supplier<T> write) {
    AtomicReference<T> written = new AtomicReference<>();
    if (!syncCoordinator.tryRunExclusively(LOCK_LABEL, () -> written.set(write.get()))) {
      throw new BusinessConflictException(
          "A P4K import or a Wiki or UEX sync is running; change the scmdb entry once it has"
              + " finished.");
    }
    return Objects.requireNonNull(written.get());
  }
}
