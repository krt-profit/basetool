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

package de.greluc.krt.profit.basetool.backend.patchchange.internal;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.PatchChangeAuditEventType;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.orgunit.api.ProfitHierarchyService;
import de.greluc.krt.profit.basetool.backend.patchchange.api.PatchChangeWrites;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Previews and triggers a patch change (REQ-PATCH-005): the record and every enabled effect commit
 * in one transaction or not at all, and the exchange feed attributes every row the trigger writes
 * to the patch change (REQ-PATCH-007). The transaction holds the history and then the Profit
 * hierarchy exclusively, so no order write and no order-linked stock write runs beside it
 * (REQ-PATCH-065).
 */
@Service
@RequiredArgsConstructor
public class PatchChangeTrigger {

  /**
   * How long each lock the trigger takes may wait. A trigger behind a stalled transaction is
   * refused with {@code PESSIMISTIC_LOCK} and records nothing (REQ-PATCH-005). The bound holds for
   * each wait, not for their sum, so several waits in turn can outlast the web.
   */
  static final Duration LOCK_WAIT_BOUND = Duration.ofSeconds(20);

  /** {@link #LOCK_WAIT_BOUND} as a {@code lock_timeout} setting. */
  private static final String LOCK_WAIT_SETTING = LOCK_WAIT_BOUND.toMillis() + "ms";

  private final PatchChangeRepository repository;
  private final PatchChangeEffects effects;
  private final WipePreview wipePreview;
  private final WipeExceptionCatalogue exceptionCatalogue;
  private final HomeLocationOffer homeLocationOffer;
  private final PatchChangeHistory history;
  private final PatchChangeLiveSync liveSync;
  private final AuditRecorder auditRecorder;
  private final AuthHelperService authHelper;
  private final PlatformTransactionManager transactionManager;
  private final ProfitHierarchyService profitHierarchy;

  /**
   * Counts what a patch change would touch now, only from what its live time selects.
   *
   * @param request the live time and options under preview
   * @return the counts of every enabled effect and what each wipe group and exception would touch
   * @throws BadRequestException when the live time lies after now or not after the previous patch
   *     change's, or a wipe exception names an unknown entry or an entry twice
   */
  @Transactional(readOnly = true)
  public @NotNull PatchChangePreviewDto preview(@NotNull PatchChangePreviewRequest request) {
    Instant liveAt =
        PatchChangeRules.requireLiveAt(
            request.liveAt(),
            Instant.now(),
            repository.findFirstByOrderByLiveAtDesc().orElse(null));
    exceptionCatalogue.requireKnown(request.options().wipeExceptions());
    PatchChangePlan plan = new PatchChangePlan(liveAt, request.options());
    PatchCounts counts = effects.preview(plan);
    return new PatchChangePreviewDto(liveAt, counts.toDtos(), wipePreview.breakdown(plan));
  }

  /**
   * Records a patch change and runs every enabled effect in one transaction, for every org unit.
   *
   * @param request the label, kind, live time, options and the typed confirmation
   * @return the recorded patch change as its history row
   * @throws BadRequestException when the label is malformed or not higher than the previous one,
   *     the confirmation differs from the label, the live time lies after now or not after the
   *     previous patch change's, a wipe exception names an unknown entry or an entry twice, or the
   *     home-location prompt is on while no curated home location is on offer
   */
  public @NotNull PatchChangeDto trigger(@NotNull TriggerPatchChangeRequest request) {
    PatchLabel label = PatchLabel.parse(request.label());
    if (!label.value().equals(request.confirmation())) {
      throw new BadRequestException("error.patch_change.confirmation_mismatch");
    }
    UUID id = UUID.randomUUID();
    TransactionTemplate transaction = new TransactionTemplate(transactionManager);
    return PatchChangeWrites.runFor(
        id,
        () ->
            Objects.requireNonNull(
                transaction.execute(_ -> triggerWithinTransaction(id, label, request))));
  }

  /**
   * Bounds the transaction's lock waits, checks the order rules under the history lock, then
   * records the patch change and runs its effects.
   *
   * @param id the id assigned before the transaction began
   * @param label the validated label
   * @param request the trigger
   * @return the recorded patch change as its history row
   */
  private @NotNull PatchChangeDto triggerWithinTransaction(
      @NotNull UUID id, @NotNull PatchLabel label, @NotNull TriggerPatchChangeRequest request) {
    repository.boundLockWaits(LOCK_WAIT_SETTING);
    repository.lockHistory();
    profitHierarchy.lockExclusively();
    PatchChange previous = repository.findFirstByOrderByLiveAtDesc().orElse(null);
    Instant now = Instant.now();
    Instant liveAt = PatchChangeRules.requireLiveAt(request.liveAt(), now, previous);
    PatchChangeRules.requireLabelAfter(label, previous);
    exceptionCatalogue.requireKnown(request.options().wipeExceptions());
    PatchChangePlan plan = new PatchChangePlan(liveAt, request.options());
    if (plan.options().homeLocationPrompt()) {
      homeLocationOffer.requireAnyOffered();
    }
    PatchChange record =
        repository.save(
            new PatchChange(
                id, label, request.kind(), plan, now, authHelper.currentUserId().orElse(null)));
    PatchCounts counts = effects.apply(new PatchChangeRun(id, label.value(), plan));
    record.recordCounts(counts);
    repository.flush();
    auditRecorder.record(
        PatchChangeAuditEventType.PATCH_CHANGE_TRIGGERED,
        id,
        label.value(),
        null,
        details(record, counts));
    liveSync.historyChanged();
    return history.toDto(record);
  }

  /**
   * Builds the trigger's audit details: kind, live time, options and counts, never free text.
   *
   * @param record the recorded patch change
   * @param counts what the effects touched
   * @return the details
   */
  private static @NotNull AuditDetails details(
      @NotNull PatchChange record, @NotNull PatchCounts counts) {
    PatchChangeOptions options = record.options();
    AuditDetails details =
        AuditDetails.of("kind", record.getKind())
            .with("liveAt", record.getLiveAt())
            .with(
                "wipeGroups",
                options.wipeGroups().stream()
                    .sorted()
                    .map(Enum::name)
                    .collect(Collectors.joining("+")))
            .with("wipeExceptions", options.wipeExceptions().size())
            .with("refinery", options.cancelRefineryOrders())
            .with("currency", options.currencyWipe())
            .with("homeLocation", options.homeLocationPrompt())
            .with("reputation", options.resetReputation())
            .with("activeLoadouts", options.resetActiveLoadouts());
    counts.asMap().forEach((kind, value) -> details.with(kind.name(), value));
    return details;
  }
}
