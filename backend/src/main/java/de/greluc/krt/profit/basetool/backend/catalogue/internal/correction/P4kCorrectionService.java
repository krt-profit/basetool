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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.CatalogueAdminLiveSync;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kImportRun;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kImportRunRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kReviewReason;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncCoordinator;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The curator's corrections of single P4K values (REQ-P4K-093, ADR-0454): reads, creates, changes
 * and lifts them, each write audited and refused while an import or sync holds the {@link
 * SyncCoordinator} lock. A correction takes effect on the next APPLY.
 */
@Service
@RequiredArgsConstructor
public class P4kCorrectionService {

  /** The holder name a correction write shows in the {@link SyncCoordinator} log lines. */
  static final String LOCK_LABEL = "P4K correction";

  /** The refusal of a curator's write to a correction the scmdb sync keeps. */
  private static final String SCMDB_FOLLOWS_SCMDB = "An scmdb correction follows the scmdb data.";

  /** The export path of a commodity's resource group. */
  private static final String RESOURCE_GROUP_PATH = "typeGuid";

  /** The German reason of a resource group assigned in a review case. */
  private static final String GROUP_CASE_REASON_DE = "Ressourcengruppe im P4K-Review zugewiesen.";

  /** The English reason of a resource group assigned in a review case. */
  private static final String GROUP_CASE_REASON_EN = "Resource group assigned in the P4K review.";

  private final P4kCorrectionRepository repository;
  private final P4kCorrectionValues values;
  private final P4kImportRunRepository runRepository;
  private final SyncCoordinator syncCoordinator;
  private final AuditRecorder auditRecorder;
  private final CatalogueAdminLiveSync adminLiveSync;
  private final ObjectProvider<P4kCorrectionService> self;

  /**
   * Pages the live or the lifted corrections that match the filter.
   *
   * @param filter live or lifted, and the source, kind, record and path to narrow to
   * @param pageable the page
   * @return the page: lifted ones last lifted first, live ones newest first
   */
  @Transactional(readOnly = true)
  @NotNull
  public Page<P4kCorrectionDto> page(
      @NotNull P4kCorrectionFilter filter, @NotNull Pageable pageable) {
    Page<P4kCorrection> corrections =
        filter.lifted()
            ? repository.findLiftedMatching(
                filter.source(), filter.kind(), filter.recordGuid(), filter.fieldPath(), pageable)
            : repository.findLiveMatching(
                filter.source(), filter.kind(), filter.recordGuid(), filter.fieldPath(), pageable);
    return corrections.map(P4kCorrectionDto::of);
  }

  /**
   * Reads one correction.
   *
   * @param id the correction
   * @return the correction
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when no correction has
   *     the id
   */
  @Transactional(readOnly = true)
  @NotNull
  public P4kCorrectionDto get(@NotNull UUID id) {
    return P4kCorrectionDto.of(load(id));
  }

  /**
   * Creates a curator's correction.
   *
   * @param request the address, value, reasons and evidence
   * @param curatorId the curator
   * @return the new correction
   * @throws BadRequestException when the kind is not correctable, the path or index reach no
   *     correctable value, the value is no JSON value of the field's type, a reason is not one
   *     line, or the evidence is no http(s) link
   * @throws BusinessConflictException when a curator's correction of the address is live, or an
   *     import or sync is running
   */
  @Transactional(propagation = Propagation.SUPPORTS)
  @NotNull
  public P4kCorrectionDto create(
      @NotNull P4kCorrectionCreateRequest request, @NotNull UUID curatorId) {
    return locked(() -> self.getObject().createWithinLock(request, curatorId));
  }

  /**
   * Creates a curator's correction; only {@link #create} calls it, holding the lock.
   *
   * @param request the address, value, reasons and evidence
   * @param curatorId the curator
   * @return the new correction
   */
  @Transactional
  @NotNull
  public P4kCorrectionDto createWithinLock(
      @NotNull P4kCorrectionCreateRequest request, @NotNull UUID curatorId) {
    P4kCorrectionPath path = parsePath(request.fieldPath());
    final String corrected =
        canonicalValue(request.kind(), path, request.listIndex(), request.correctedValue());
    if (repository
        .findLive(
            request.kind(),
            request.recordGuid(),
            path.text(),
            request.listIndex(),
            P4kCorrectionSource.CURATOR)
        .isPresent()) {
      throw new BusinessConflictException("A curator's correction of this value is live.");
    }
    P4kCorrection correction = new P4kCorrection();
    correction.setKind(request.kind());
    correction.setRecordGuid(request.recordGuid());
    correction.setFieldPath(path.text());
    correction.setListIndex(request.listIndex());
    correction.setSource(P4kCorrectionSource.CURATOR);
    correction.setCorrectedValue(corrected);
    correction.setReasonDe(P4kCorrectionReasons.oneLine(request.reasonDe()));
    correction.setReasonEn(P4kCorrectionReasons.oneLine(request.reasonEn()));
    correction.setEvidenceUrl(evidence(request.evidenceUrl()));
    correction.setCreatedBy(curatorId);
    correction.setMadeAgainstRunId(
        runRepository.findFirstByOrderByAppliedAtDesc().map(P4kImportRun::getId).orElse(null));
    P4kCorrection saved = repository.saveAndFlush(correction);
    auditRecorder.record(
        CatalogueAuditEventType.CATALOGUE_CORRECTION_CREATED,
        saved.getId(),
        P4kCorrectionAudit.subject(saved),
        null,
        P4kCorrectionAudit.details(saved));
    adminLiveSync.correctionsChanged();
    return P4kCorrectionDto.of(saved);
  }

  /**
   * Changes a live curator's correction; a changed reason or evidence keeps the earlier one in the
   * reason history.
   *
   * @param id the correction
   * @param request the new value, reasons and evidence and the version the curator saw
   * @param curatorId the curator
   * @return the changed correction
   * @throws BadRequestException when the correction is lifted or the scmdb sync's, or a value is
   *     invalid as for {@link #create}
   * @throws BusinessConflictException when an import or sync is running
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the version is
   *     stale
   */
  @Transactional(propagation = Propagation.SUPPORTS)
  @NotNull
  public P4kCorrectionDto change(
      @NotNull UUID id, @NotNull P4kCorrectionChangeRequest request, @NotNull UUID curatorId) {
    return locked(() -> self.getObject().changeWithinLock(id, request, curatorId));
  }

  /**
   * Changes a live curator's correction; only {@link #change} calls it, holding the lock.
   *
   * @param id the correction
   * @param request the new value, reasons and evidence and the version the curator saw
   * @param curatorId the curator
   * @return the changed correction
   */
  @Transactional
  @NotNull
  public P4kCorrectionDto changeWithinLock(
      @NotNull UUID id, @NotNull P4kCorrectionChangeRequest request, @NotNull UUID curatorId) {
    P4kCorrection correction = loadLiveCurators(id, request.version());
    final String corrected =
        canonicalValue(
            correction.getKind(),
            correction.path(),
            correction.getListIndex(),
            request.correctedValue());
    final String reasonDe = P4kCorrectionReasons.oneLine(request.reasonDe());
    final String reasonEn = P4kCorrectionReasons.oneLine(request.reasonEn());
    final String evidenceUrl = evidence(request.evidenceUrl());
    List<String> changed = new ArrayList<>();
    if (correction.replaceValue(corrected)) {
      changed.add("correctedValue");
    }
    if (!reasonDe.equals(correction.getReasonDe())) {
      changed.add("reasonDe");
    }
    if (!reasonEn.equals(correction.getReasonEn())) {
      changed.add("reasonEn");
    }
    final boolean markerChanged = !changed.isEmpty();
    if (!Objects.equals(evidenceUrl, correction.getEvidenceUrl())) {
      changed.add("evidenceUrl");
    }
    if (changed.isEmpty()) {
      return P4kCorrectionDto.of(correction);
    }
    if (changed.size() > 1 || !changed.contains("correctedValue")) {
      correction
          .getReasonHistory()
          .add(
              new P4kCorrectionReasonVersion(
                  correction.getReasonDe(),
                  correction.getReasonEn(),
                  correction.getEvidenceUrl(),
                  Instant.now(),
                  curatorId));
    }
    correction.setReasonDe(reasonDe);
    correction.setReasonEn(reasonEn);
    correction.setEvidenceUrl(evidenceUrl);
    P4kCorrection saved = repository.saveAndFlush(correction);
    auditRecorder.record(
        CatalogueAuditEventType.CATALOGUE_CORRECTION_CHANGED,
        saved.getId(),
        P4kCorrectionAudit.subject(saved),
        null,
        P4kCorrectionAudit.details(saved).with("changed", String.join(",", changed)));
    adminLiveSync.correctionsChanged();
    if (markerChanged) {
      adminLiveSync.markerChanged(saved);
    }
    return P4kCorrectionDto.of(saved);
  }

  /**
   * Lifts a live curator's correction: the next APPLY imports the raw value again.
   *
   * @param id the correction
   * @param version the version the curator saw
   * @param curatorId the curator
   * @return the lifted correction
   * @throws BadRequestException when the correction is lifted already or the scmdb sync's
   * @throws BusinessConflictException when an import or sync is running
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the version is
   *     stale
   */
  @Transactional(propagation = Propagation.SUPPORTS)
  @NotNull
  public P4kCorrectionDto lift(@NotNull UUID id, long version, @NotNull UUID curatorId) {
    return locked(() -> self.getObject().liftWithinLock(id, version, curatorId));
  }

  /**
   * Lifts a live curator's correction; only {@link #lift} calls it, holding the lock.
   *
   * @param id the correction
   * @param version the version the curator saw
   * @param curatorId the curator
   * @return the lifted correction
   */
  @Transactional
  @NotNull
  public P4kCorrectionDto liftWithinLock(@NotNull UUID id, long version, @NotNull UUID curatorId) {
    P4kCorrection correction = loadLiveCurators(id, version);
    liftLive(correction, curatorId);
    return P4kCorrectionDto.of(correction);
  }

  /**
   * Applies a curator's {@code KEEP} of a correction's review case inside the caller's transaction:
   * for a changed raw value, the raw value the last applying run saw becomes the one the live
   * correction stands against (REQ-P4K-095).
   *
   * @param correctionId the correction the case is about
   * @param reason the case's reason
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when no correction has
   *     the id
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void keepFromCase(@NotNull UUID correctionId, @NotNull P4kReviewReason reason) {
    if (reason != P4kReviewReason.CORRECTION_RAW_CHANGED) {
      return;
    }
    P4kCorrection correction = load(correctionId);
    if (correction.isLive() && correction.getLastSeenRawValue() != null) {
      correction.setRawValue(correction.getLastSeenRawValue());
      adminLiveSync.correctionsChanged();
    }
  }

  /**
   * Applies a curator's {@code LIFT} of a correction's review case inside the caller's transaction:
   * lifts the correction unless it is lifted already (REQ-P4K-095).
   *
   * @param correctionId the correction the case is about
   * @param curatorId the curator
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when no correction has
   *     the id
   * @throws BadRequestException when the correction is the scmdb sync's
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void liftFromCase(@NotNull UUID correctionId, @NotNull UUID curatorId) {
    P4kCorrection correction = load(correctionId);
    if (correction.getSource() != P4kCorrectionSource.CURATOR) {
      throw new BadRequestException(SCMDB_FOLLOWS_SCMDB);
    }
    if (correction.isLive()) {
      liftLive(correction, curatorId);
    }
  }

  /**
   * Corrects a commodity record's resource group to the group an admin assigned in a {@code
   * NO_RESOURCE_GROUP} case, inside the caller's transaction (REQ-P4K-025); the caller holds the
   * {@link SyncCoordinator} lock.
   *
   * @param recordGuid the GUID of the material's commodity record
   * @param groupGuid the P4K GUID of the assigned resource group
   * @param curatorId the resolving admin
   * @return the new correction
   * @throws BusinessConflictException when a curator's correction of the record's group is live
   */
  @Transactional(propagation = Propagation.MANDATORY)
  @NotNull
  public P4kCorrectionDto correctResourceGroupFromCase(
      @NotNull UUID recordGuid, @NotNull UUID groupGuid, @NotNull UUID curatorId) {
    return createWithinLock(
        new P4kCorrectionCreateRequest(
            P4kKind.COMMODITY,
            recordGuid,
            RESOURCE_GROUP_PATH,
            null,
            '"' + groupGuid.toString() + '"',
            GROUP_CASE_REASON_DE,
            GROUP_CASE_REASON_EN,
            null),
        curatorId);
  }

  /**
   * Lifts a live correction and audits it.
   *
   * @param correction the live correction
   * @param curatorId the curator
   */
  private void liftLive(@NotNull P4kCorrection correction, @NotNull UUID curatorId) {
    correction.setLiftedAt(Instant.now());
    correction.setLiftedBy(curatorId);
    repository.saveAndFlush(correction);
    auditRecorder.record(
        CatalogueAuditEventType.CATALOGUE_CORRECTION_LIFTED,
        correction.getId(),
        P4kCorrectionAudit.subject(correction),
        null,
        P4kCorrectionAudit.details(correction));
    adminLiveSync.correctionsChanged();
    adminLiveSync.markerChanged(correction);
  }

  /**
   * Runs a write under the {@link SyncCoordinator} lock.
   *
   * @param write the write
   * @return its result
   * @throws BusinessConflictException when an import or sync holds the lock
   */
  @NotNull
  private P4kCorrectionDto locked(@NotNull Supplier<P4kCorrectionDto> write) {
    AtomicReference<P4kCorrectionDto> written = new AtomicReference<>();
    if (!syncCoordinator.tryRunExclusively(LOCK_LABEL, () -> written.set(write.get()))) {
      throw new BusinessConflictException(
          "A P4K import or a Wiki or UEX sync is running; change the correction once it has"
              + " finished.");
    }
    return Objects.requireNonNull(written.get());
  }

  /**
   * Loads a correction.
   *
   * @param id the correction
   * @return the correction
   */
  @NotNull
  private P4kCorrection load(@NotNull UUID id) {
    return Entities.require(
        repository.findById(id), () -> "P4K correction " + id + " was not found.");
  }

  /**
   * Loads a live curator's correction at the version the curator saw.
   *
   * @param id the correction
   * @param version the version the curator saw
   * @return the correction
   */
  @NotNull
  private P4kCorrection loadLiveCurators(@NotNull UUID id, long version) {
    P4kCorrection correction = load(id);
    OptimisticLock.checkRequired(correction.getVersion(), version, P4kCorrection.class, id);
    if (!correction.isLive()) {
      throw new BadRequestException("The correction is lifted already.");
    }
    if (correction.getSource() != P4kCorrectionSource.CURATOR) {
      throw new BadRequestException(SCMDB_FOLLOWS_SCMDB);
    }
    return correction;
  }

  /**
   * Parses a field path.
   *
   * @param text the path text
   * @return the path
   */
  @NotNull
  private static P4kCorrectionPath parsePath(@NotNull String text) {
    try {
      return P4kCorrectionPath.parse(text);
    } catch (IllegalArgumentException e) {
      throw new BadRequestException("The field path is not valid: " + e.getMessage(), e);
    }
  }

  /**
   * Checks an address and brings a value into the canonical JSON of its field.
   *
   * @param kind the kind
   * @param path the path
   * @param listIndex the list entry, or {@code null}
   * @param json the value as JSON
   * @return the canonical JSON
   */
  @NotNull
  private String canonicalValue(
      @NotNull P4kKind kind,
      @NotNull P4kCorrectionPath path,
      @Nullable Integer listIndex,
      @NotNull String json) {
    if (!P4kCorrectableKinds.isCorrectable(kind)) {
      throw new BadRequestException("Records of kind " + kind + " are not corrected.");
    }
    try {
      return values.canonicalAt(kind, path, listIndex, json);
    } catch (IllegalArgumentException e) {
      throw new BadRequestException(
          Objects.requireNonNullElse(e.getMessage(), "The value does not fit the field."), e);
    }
  }

  /**
   * Checks an evidence link.
   *
   * @param url the link, or {@code null}
   * @return the trimmed link, {@code null} for none
   */
  @Nullable
  private static String evidence(@Nullable String url) {
    if (url == null || url.isBlank()) {
      return null;
    }
    String trimmed = url.strip();
    URI uri;
    try {
      uri = new URI(trimmed);
    } catch (URISyntaxException e) {
      throw new BadRequestException("The evidence is no http(s) link.", e);
    }
    String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
    if (!(scheme.equals("https") || scheme.equals("http")) || uri.getHost() == null) {
      throw new BadRequestException("The evidence is no http(s) link.");
    }
    return trimmed;
  }
}
