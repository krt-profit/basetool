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
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialCategory;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialReferenceDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kKeyedRow;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The P4K review list (REQ-P4K-016, ADR-0336): lists the open cases and resolves one as keep or
 * hide, a material's missing resource group by assigning an existing group (REQ-P4K-025), or a
 * resource that joins no single commodity by assigning a material (REQ-P4K-024). A hide stamps
 * {@code p4k_hidden_at} on the row, which drops it out of every picker like the sweep's stamp
 * (REQ-P4K-013), and no later match lifts it; a hide of a storage case hides the storage places on
 * its starmap object instead (REQ-P4K-088). A correction's case is kept or lifts its correction
 * (REQ-P4K-095). Each resolution stores the admin and the time and records one {@code CATALOGUE}
 * audit event (REQ-P4K-046); a hide or an assignment changes what catalogue readers see and is
 * announced through {@link P4kCatalogueChange}, and every resolution reaches the other admins'
 * review lists, a hidden item also their item lists (REQ-FE-015).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class P4kReviewService {

  private final P4kReviewCaseRepository caseRepository;
  private final P4kImportChangeRepository changeRepository;
  private final EntityManager entityManager;
  private final AuditRecorder auditRecorder;
  private final MaterialRepository materialRepository;
  private final MaterialCategoryRepository categoryRepository;
  private final P4kCatalogueChange catalogueChange;
  private final CatalogueAdminLiveSync adminLiveSync;
  private final SyncCoordinator syncCoordinator;
  private final P4kCatalogueRevision revision;
  private final LocationService locationService;
  private final P4kCorrectionService correctionService;
  private final ItemSelectabilityAnnouncer selectability;

  /** This service's proxy, so a resolution's transaction runs inside the lock. */
  private final ObjectProvider<P4kReviewService> self;

  /** The refusal while another run or admin holds the lock. */
  static final String BUSY =
      "A P4K import, a Wiki or UEX sync or another admin's change is running;"
          + " review once it has finished.";

  /** The holder name a resolution shows in the {@link SyncCoordinator} log lines. */
  static final String RESOLVE_LOCK_LABEL = "P4K review resolution";

  /** The reasons of a resource whose join yields no single commodity (REQ-P4K-024). */
  private static final Set<P4kReviewReason> RESOURCE_JOINS =
      Set.of(P4kReviewReason.RESOURCE_JOIN_NONE, P4kReviewReason.RESOURCE_JOIN_SEVERAL);

  /**
   * Pages the open cases, oldest first.
   *
   * @param pageable the page
   * @return the page of cases with their record and row names
   */
  @NotNull
  public Page<P4kReviewCaseDto> openCases(@NotNull Pageable pageable) {
    Page<P4kReviewCase> page =
        caseRepository.findByStatusOrderByCreatedAtAscIdAsc(P4kReviewStatus.OPEN, pageable);
    Map<UUID, String> rowNames = rowNames(page.getContent());
    Map<RecordKey, P4kImportChange> records = reviewRows(page.getContent());
    return page.map(c -> toDto(c, rowNames, records));
  }

  /**
   * Reads the case and its source path for the review workspace.
   *
   * @param cases the cases to display
   * @return the cases with the last report evidence
   */
  List<P4kReviewCaseSource> workspaceCases(@NotNull List<P4kReviewCase> cases) {
    Map<UUID, String> names = rowNames(cases);
    Map<RecordKey, P4kImportChange> reports = reviewRows(cases);
    return cases.stream()
        .map(review -> {
          P4kImportChange report = reviewRow(review, reports);
          return new P4kReviewCaseSource(
              toDto(review, names, reports), report == null ? null : report.getRecordPath());
        })
        .toList();
  }

  /**
   * Resolves an open case as keep or hide, a {@code NO_RESOURCE_GROUP} case by assigning a resource
   * group to its material, held for every later APPLY by a curator's correction of its commodity
   * record's {@code typeGuid} (REQ-P4K-025), or a {@code RESOURCE_JOIN_NONE} / {@code
   * RESOURCE_JOIN_SEVERAL} case by assigning the material its {@code ResourceType} stands for;
   * every later APPLY links that resource's recipe lines to the assigned material (REQ-P4K-024).
   *
   * @param caseId the case
   * @param resolution keep, hide, assign or lift
   * @param categoryId the resource group an {@code ASSIGN} of a missing group gives the material,
   *     else {@code null}
   * @param materialId the material an {@code ASSIGN} of a resource gives its recipe lines, else
   *     {@code null}
   * @param version the case version the admin saw
   * @param adminId the resolving admin
   * @return the resolved case
   * @throws NotFoundException when no case has the id
   * @throws BadRequestException when the case is already resolved, the resolution is {@code
   *     RESOLVED}, which only a run sets, {@code ASSIGN} does not meet an assignable case and a
   *     live resource group or material, a missing group's material no longer exists, or a
   *     correction's case meets anything but keep or lift, or another case a lift
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the version is
   *     stale
   * @throws BusinessConflictException when an APPLY or a Wiki or UEX sync holds the {@link
   *     SyncCoordinator} lock over the rows a resolution writes, or a curator's correction of the
   *     assigned material's resource group is live
   */
  @Transactional(propagation = Propagation.SUPPORTS)
  @NotNull
  public P4kReviewCaseDto resolve(
      @NotNull UUID caseId,
      @NotNull P4kReviewResolution resolution,
      @Nullable UUID categoryId,
      @Nullable UUID materialId,
      long version,
      @NotNull UUID adminId) {
    AtomicReference<P4kReviewCaseDto> resolved = new AtomicReference<>();
    boolean ran =
        syncCoordinator.tryRunExclusively(
            RESOLVE_LOCK_LABEL,
            () ->
                resolved.set(
                    self.getObject()
                        .resolveWithinLock(
                            caseId, resolution, categoryId, materialId, version, adminId)));
    if (!ran) {
      throw new BusinessConflictException(BUSY);
    }
    return Objects.requireNonNull(resolved.get());
  }

  /**
   * Resolves an open case in its own transaction; only {@link #resolve} calls it, holding the
   * {@link SyncCoordinator} lock for the whole transaction.
   *
   * @param caseId the case
   * @param resolution keep, hide, assign or lift
   * @param categoryId the resource group an {@code ASSIGN} of a missing group gives the material,
   *     else {@code null}
   * @param materialId the material an {@code ASSIGN} of a resource gives its recipe lines, else
   *     {@code null}
   * @param version the case version the admin saw
   * @param adminId the resolving admin
   * @return the resolved case
   * @throws NotFoundException when no case has the id
   * @throws BadRequestException when {@link #resolve} would refuse the resolution
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the version is
   *     stale
   */
  @Transactional
  @NotNull
  public P4kReviewCaseDto resolveWithinLock(
      @NotNull UUID caseId,
      @NotNull P4kReviewResolution resolution,
      @Nullable UUID categoryId,
      @Nullable UUID materialId,
      long version,
      @NotNull UUID adminId) {
    if (resolution == P4kReviewResolution.RESOLVED || resolution == P4kReviewResolution.APPLIED) {
      throw new BadRequestException("A review case is resolved as keep or hide.");
    }
    P4kReviewCase reviewCase =
        Entities.require(
            caseRepository.findById(caseId), () -> "P4K review case " + caseId + " was not found.");
    OptimisticLock.checkRequired(reviewCase.getVersion(), version, P4kReviewCase.class, caseId);
    if (reviewCase.getStatus() != P4kReviewStatus.OPEN) {
      throw new BadRequestException("The review case is already resolved.");
    }
    if (reviewCase.isShipRepairPending()) {
      throw new BusinessConflictException("The ship identity repair is waiting for an import.");
    }
    if (reviewCase.getKind() == P4kKind.SHIP_PLEDGE && resolution == P4kReviewResolution.HIDE) {
      throw new BadRequestException("A pledge-dataset case is resolved as keep.");
    }
    boolean correctionCase = reviewCase.getReason().isCorrection();
    if (correctionCase
        ? resolution != P4kReviewResolution.KEEP
            && (resolution != P4kReviewResolution.LIFT || !reviewCase.getReason().isLiftable())
        : resolution == P4kReviewResolution.LIFT) {
      throw new BadRequestException(
          "A correction's case is resolved as keep or, where it names a curator's correction, lift;"
              + " no other case is lifted.");
    }
    if (correctionCase) {
      resolveCorrection(reviewCase, resolution, adminId);
    }
    boolean groupCase = reviewCase.getReason() == P4kReviewReason.NO_RESOURCE_GROUP;
    boolean resourceCase = RESOURCE_JOINS.contains(reviewCase.getReason());
    if ((groupCase && resolution != P4kReviewResolution.ASSIGN)
        || (!groupCase && !resourceCase && resolution == P4kReviewResolution.ASSIGN)) {
      throw new BadRequestException(
          "A missing resource group is resolved by assigning a group, a resource without a single"
              + " commodity may be resolved by assigning a material, and no other case is.");
    }
    boolean assign = resolution == P4kReviewResolution.ASSIGN;
    final MaterialCategory group = groupCase ? liveGroup(categoryId) : null;
    final Material ungrouped = groupCase ? caseMaterial(reviewCase) : null;
    final Material material = assign && resourceCase ? liveMaterial(materialId) : null;
    Instant now = Instant.now();
    reviewCase.setStatus(P4kReviewStatus.REVIEWED);
    reviewCase.setResolution(resolution);
    reviewCase.setResolvedBy(adminId);
    reviewCase.setResolvedAt(now);
    boolean storageCase = reviewCase.getReason().isStoragePlace();
    int placesHidden = 0;
    if (resolution == P4kReviewResolution.HIDE && reviewCase.getRowId() != null) {
      if (storageCase) {
        placesHidden = locationService.hideStoragePlace(reviewCase.getRowId()) ? 1 : 0;
      } else {
        hide(reviewCase.getKind(), reviewCase.getRowId(), now);
      }
    }
    if (ungrouped != null && group != null) {
      ungrouped.setCategory(group);
      UUID recordGuid = ungrouped.getP4kUuid();
      if (recordGuid != null) {
        correctionService.correctResourceGroupFromCase(
            recordGuid, Objects.requireNonNull(group.getP4kUuid()), adminId);
      }
    }
    if (material != null) {
      reviewCase.setRowId(material.getId());
    }
    caseRepository.saveAndFlush(reviewCase);
    revision.changed();
    if (resolution != P4kReviewResolution.KEEP && resolution != P4kReviewResolution.LIFT) {
      catalogueChange.announce();
    }
    adminLiveSync.reviewChanged();
    AuditDetails details =
        AuditDetails.of("kind", reviewCase.getKind().name())
            .with("reason", reviewCase.getReason().name())
            .with("rowId", reviewCase.getRowId());
    if (correctionCase) {
      details.with("correctionId", reviewCase.getCorrectionId());
    }
    if (storageCase && resolution == P4kReviewResolution.HIDE) {
      details.with("placesHidden", placesHidden);
    }
    auditRecorder.record(
        switch (resolution) {
          case KEEP -> CatalogueAuditEventType.CATALOGUE_P4K_REVIEW_KEPT;
          case HIDE -> CatalogueAuditEventType.CATALOGUE_P4K_REVIEW_HIDDEN;
          case LIFT -> CatalogueAuditEventType.CATALOGUE_P4K_REVIEW_LIFTED;
          case ASSIGN ->
              material == null
                  ? CatalogueAuditEventType.CATALOGUE_P4K_REVIEW_GROUP_ASSIGNED
                  : CatalogueAuditEventType.CATALOGUE_P4K_REVIEW_MATERIAL_ASSIGNED;
          case APPLIED, RESOLVED ->
              throw new IllegalStateException("A workspace resolution reached the legacy path.");
        },
        reviewCase.getId(),
        reviewCase.getGuid().toString(),
        null,
        group == null ? details : details.with("groupId", group.getId()));
    List<P4kReviewCase> resolved = List.of(reviewCase);
    return toDto(reviewCase, rowNames(resolved), reviewRows(resolved));
  }

  /**
   * Carries a correction case's resolution to its correction: a keep of a changed raw value accepts
   * that raw value, a lift lifts the correction (REQ-P4K-095).
   *
   * @param reviewCase the correction's case
   * @param resolution keep or lift
   * @param curatorId the resolving curator
   * @throws BadRequestException when a lift meets a case that names no correction or an scmdb one
   */
  private void resolveCorrection(
      @NotNull P4kReviewCase reviewCase,
      @NotNull P4kReviewResolution resolution,
      @NotNull UUID curatorId) {
    UUID correctionId = reviewCase.getCorrectionId();
    if (correctionId == null) {
      if (resolution == P4kReviewResolution.LIFT) {
        throw new BadRequestException("The review case names no correction to lift.");
      }
      return;
    }
    if (resolution == P4kReviewResolution.LIFT) {
      correctionService.liftFromCase(correctionId, curatorId);
    } else {
      correctionService.keepFromCase(correctionId, reviewCase.getReason());
    }
  }

  /**
   * Loads the resource group an {@code ASSIGN} names: a P4K group neither stamped nor hidden.
   *
   * @param categoryId the group, or {@code null}
   * @return the group
   * @throws BadRequestException when the id names no live resource group
   */
  @NotNull
  private MaterialCategory liveGroup(@Nullable UUID categoryId) {
    MaterialCategory found =
        categoryId == null ? null : categoryRepository.findById(categoryId).orElse(null);
    if (found == null || found.getP4kUuid() == null || found.isP4kRetired()) {
      throw new BadRequestException("Assign an existing resource group.");
    }
    return found;
  }

  /**
   * Loads the material a {@code NO_RESOURCE_GROUP} case is about.
   *
   * @param reviewCase the case
   * @return the material
   * @throws BadRequestException when the material no longer exists; the next APPLY closes such a
   *     case by itself
   */
  @NotNull
  private Material caseMaterial(@NotNull P4kReviewCase reviewCase) {
    UUID rowId = reviewCase.getRowId();
    Material found = rowId == null ? null : materialRepository.findById(rowId).orElse(null);
    if (found == null || found.isP4kRetired()) {
      throw new BadRequestException("The material of this case is no longer active.");
    }
    return found;
  }

  /**
   * Lists the materials an {@code ASSIGN} of a resource may pick: every material neither stamped
   * nor hidden, by name.
   *
   * @return the live materials
   */
  @NotNull
  public List<MaterialReferenceDto> liveMaterials() {
    return materialRepository.findAll(Sort.by("name")).stream()
        .filter(material -> !material.isP4kRetired())
        .map(MaterialReferenceDto::of)
        .toList();
  }

  /**
   * Loads the material an {@code ASSIGN} of a resource names: one neither stamped nor hidden.
   *
   * @param materialId the material, or {@code null}
   * @return the material
   * @throws BadRequestException when the id names no live material
   */
  @NotNull
  private Material liveMaterial(@Nullable UUID materialId) {
    Material found =
        materialId == null ? null : materialRepository.findById(materialId).orElse(null);
    if (found == null || found.isP4kRetired()) {
      throw new BadRequestException("Assign an existing material.");
    }
    return found;
  }

  /**
   * Hides a row; a row that no longer exists leaves nothing to hide. A hidden item leaves the admin
   * item list, so the hide announces that list's section after the commit (REQ-P4K-048).
   *
   * @param kind the kind
   * @param rowId the row
   * @param now the time of the hide
   */
  private void hide(@NotNull P4kKind kind, @NotNull UUID rowId, @NotNull Instant now) {
    List<P4kKeyedRow> rows =
        entityManager
            .createQuery(P4kSweepTarget.of(kind).rowsByIdQuery(), P4kKeyedRow.class)
            .setParameter("ids", List.of(rowId))
            .getResultList();
    ItemSelectability before =
        ItemSelectability.of(
            rows.stream()
                .filter(GameItem.class::isInstance)
                .map(GameItem.class::cast)
                .toArray(GameItem[]::new));
    rows.forEach(row -> row.setP4kHiddenAt(now));
    selectability.announceChanges(before);
    if (kind == P4kKind.ITEM && !rows.isEmpty()) {
      adminLiveSync.itemsChanged();
    }
  }

  /**
   * Reads the names of the rows a page of cases names, one query per kind.
   *
   * @param cases the cases
   * @return the row names by row id
   */
  @NotNull
  private Map<UUID, String> rowNames(@NotNull List<P4kReviewCase> cases) {
    Map<P4kKind, Set<UUID>> idsByKind = new EnumMap<>(P4kKind.class);
    for (P4kReviewCase c : cases) {
      if (c.getRowId() != null) {
        idsByKind.computeIfAbsent(c.getKind(), _ -> new HashSet<>()).add(c.getRowId());
      }
    }
    Map<UUID, String> names = new HashMap<>();
    idsByKind.forEach((kind, ids) ->
        entityManager
            .createQuery(P4kSweepTarget.of(kind).rowNamesQuery(), Object[].class)
            .setParameter("ids", ids)
            .getResultList()
            .forEach(tuple -> names.put((UUID) tuple[0], (String) tuple[1])));
    return names;
  }

  /**
   * Reads the {@code REVIEW} report rows of the last runs that found a page of cases, which name
   * the record.
   *
   * @param cases the cases
   * @return the report rows by kind, GUID, reason and run
   */
  @NotNull
  private Map<RecordKey, P4kImportChange> reviewRows(@NotNull List<P4kReviewCase> cases) {
    Set<UUID> runs = cases.stream().map(P4kReviewCase::getLastRunId).collect(Collectors.toSet());
    if (runs.isEmpty()) {
      return Map.of();
    }
    Set<UUID> guids = cases.stream().map(P4kReviewCase::getGuid).collect(Collectors.toSet());
    return changeRepository
        .findByChangeTypeAndRunIdInAndGuidIn(P4kChangeType.REVIEW, runs, guids)
        .stream()
        .collect(
            Collectors.toMap(
                c -> new RecordKey(c.getKind(), c.getGuid(), c.getFieldName(), c.getRunId()),
                c -> c,
                (first, _) -> first));
  }

  /**
   * Maps a case.
   *
   * @param c the case
   * @param rowNames the row names by row id
   * @param records the {@code REVIEW} report rows by kind, GUID, reason and run
   * @return its DTO
   */
  @NotNull
  private static P4kReviewCaseDto toDto(
      @NotNull P4kReviewCase c,
      @NotNull Map<UUID, String> rowNames,
      @NotNull Map<RecordKey, P4kImportChange> records) {
    P4kImportChange record = reviewRow(c, records);
    return new P4kReviewCaseDto(
        c.getId(),
        Objects.requireNonNullElse(c.getVersion(), 0L),
        c.getKind(),
        c.getGuid(),
        c.getReason(),
        c.getStatus(),
        record == null ? null : record.getClassName(),
        record == null ? null : record.getNameEn(),
        c.getRowId(),
        c.getRowId() == null ? null : rowNames.get(c.getRowId()),
        c.getOtherRowId(),
        c.getFirstRunId(),
        c.getLastRunId(),
        c.getCreatedAt(),
        c.getResolution(),
        c.getResolvedAt(),
        c.getCorrectionId());
  }

  @Nullable
  private static P4kImportChange reviewRow(
      P4kReviewCase c, Map<RecordKey, P4kImportChange> records) {
    return records.get(
        new RecordKey(c.getKind(), c.getGuid(), c.getReason().name(), c.getLastRunId()));
  }

  /**
   * The key of a {@code REVIEW} report row.
   *
   * @param kind the kind
   * @param guid the GUID
   * @param reason the review reason's name
   * @param runId the run
   */
  private record RecordKey(
      @NotNull P4kKind kind, @Nullable UUID guid, @Nullable String reason, @Nullable UUID runId) {}
}
