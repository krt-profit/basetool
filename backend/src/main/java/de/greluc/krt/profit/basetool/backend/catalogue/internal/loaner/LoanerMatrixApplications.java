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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrantOutcome;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrantTrigger;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.CatalogueAdminLiveSync;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.CatalogueTriggerEffects;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ConceptMarkCause;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import java.time.Clock;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Applies kept revisions of the loaner matrix (REQ-HANGAR-031…033, REQ-HANGAR-039). A revision
 * applies as a whole, automatically and as the system, once every text of it is resolved and it
 * drops at most half of the rows of the revision in force; one that drops more waits for an
 * administrator. Until then the revision in force stays. An administrator can also put an earlier
 * kept revision in force again. Applying moves the matrix's concept marks, brings the members'
 * loaners in line (REQ-HANGAR-036), records {@code CATALOGUE_LOANER_REVISION_APPLIED} with the
 * loaner totals and supersedes the waiting notice; a revision that starts waiting tells the
 * administrators.
 *
 * <p>Every caller holds the loaner-grants lock ({@link ShipTypeRepository#lockLoanerGrants()}), so
 * no two triggers judge the matrix on a stale read.
 */
@Service
@RequiredArgsConstructor
public class LoanerMatrixApplications {

  private final ShipTypeRepository shipTypes;
  private final LoanerMatrixStates states;
  private final LoanerMatrixMarks marks;
  private final CatalogueTriggerEffects triggerEffects;
  private final LoanerMatrixApplicationRepository applications;
  private final AuditRecorder auditRecorder;
  private final ApplicationEventPublisher eventPublisher;
  private final AuthHelperService authHelper;
  private final CatalogueAdminLiveSync liveSync;
  private final LoanerRollbackTargets rollbackTargets;
  private final Clock clock;

  /**
   * Reads why the pending revision waits, before a mapping write changes anything.
   *
   * @return the reason, or {@code null} when none waits
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public @Nullable LoanerWaitingReason waitingReason() {
    return states.current().waitingReason();
  }

  /**
   * Applies the pending revision when it may apply and nothing applied it yet, as a read that found
   * the article unchanged does; a revision that waits stays waiting without a new notice.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void settlePending() {
    LoanerMatrixState state = states.current();
    settle(state, false, state.waitingReason());
  }

  /**
   * Settles a revision a read kept: applies it when it may apply, else tells the administrators it
   * waits.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void revisionKept() {
    settle(states.current(), true, null);
  }

  /**
   * Lists the texts the revision in force holds; a mapping write on any other text changes no
   * member's loaners and no concept mark.
   *
   * @return the texts of the revision in force, empty before the first applied revision
   */
  @Transactional(propagation = Propagation.MANDATORY)
  @NotNull
  Set<LoanerTextKey> inForceTexts() {
    return states.current().appliedMatrix().textKeys();
  }

  /**
   * Follows a change of the texts' mappings: the revision in force is read through them at once, so
   * the matrix's concept marks and the members' loaners follow under the writer as actor, a {@link
   * LoanerGrantTrigger#MAPPING} trigger (REQ-HANGAR-036). The caller then calls {@link
   * #settleAfterMappings(LoanerWaitingReason)}.
   *
   * @return what the mapping did to the members' loaners, for the mapping's own audit event
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull LoanerGrantOutcome mappingsChanged() {
    return readThroughMappings(LoanerGrantTrigger.MAPPING);
  }

  /**
   * Follows a merge of two ship types (REQ-DATA-042, REQ-HANGAR-041): the merged type's mappings
   * name the survivor now, so the revision in force is read through them, the survivor takes the
   * matrix's share of the concept mark, and the members' loaners follow under the merge's actor, a
   * {@link LoanerGrantTrigger#SHIP_TYPE_MERGE} trigger. The caller holds the loaner-grants lock.
   *
   * @return what the merge did to the members' loaners, for the merge's own audit event
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull LoanerGrantOutcome shipTypesMerged() {
    return readThroughMappings(LoanerGrantTrigger.SHIP_TYPE_MERGE);
  }

  /**
   * Reads the revision in force through the current mappings, moves the matrix's concept marks with
   * it and hands the trigger on.
   *
   * @param trigger the trigger that changed the mappings
   * @return what the trigger did to the members' loaners
   */
  private @NotNull LoanerGrantOutcome readThroughMappings(@NotNull LoanerGrantTrigger trigger) {
    return triggerEffects.settle(
        trigger, ConceptMarkCause.MATRIX, marks.refresh(states.current().appliedMatrix()));
  }

  /**
   * Settles the pending revision after a change of the texts' mappings: it applies when its last
   * open text was resolved, or tells the administrators when it starts waiting for them past the
   * threshold.
   *
   * @param before why the pending revision waited before the change, or {@code null}
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void settleAfterMappings(@Nullable LoanerWaitingReason before) {
    settle(states.current(), false, before);
  }

  /**
   * Applies the pending revision an administrator releases past the half-rows threshold; the
   * administrator is the actor.
   *
   * @param revisionId the revision the administrator confirmed
   * @return the revision, now in force
   * @throws BusinessConflictException when that revision does not wait past the threshold, because
   *     a newer one was read, a text of it is open, or it applied meanwhile
   */
  @Transactional
  public @NotNull LoanerMatrixRevisionDto applyPastThreshold(@NotNull UUID revisionId) {
    shipTypes.lockLoanerGrants();
    LoanerMatrixState state = states.current();
    LoanerMatrixState.Pending pending = state.pending();
    if (pending == null
        || !pending.revision().getId().equals(revisionId)
        || pending.reason() != LoanerWaitingReason.ROW_THRESHOLD) {
      throw new BusinessConflictException(
          "The loaner matrix revision no longer waits for an administrator to apply it.");
    }
    apply(state, pending, LoanerApplyMode.PAST_THRESHOLD);
    return LoanerMatrixRevisionDto.of(pending.revision());
  }

  /**
   * Puts an earlier kept revision in force again, the administrator as actor (REQ-HANGAR-039). It
   * stays in force until a newer revision applies: the revision pending at the rollback is set
   * aside, so it neither waits nor applies automatically, and the rollback's applied notice
   * supersedes its waiting notice.
   *
   * @param revisionId the revision the administrator chose
   * @return the revision, now in force, with what the rollback did to the members' loaners
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when no revision has the
   *     id
   * @throws BusinessConflictException when the revision is in force, pending, or has an open text
   */
  @Transactional
  public @NotNull LoanerRollbackResultDto rollback(@NotNull UUID revisionId) {
    shipTypes.lockLoanerGrants();
    LoanerMatrixState state = states.current();
    LoanerRollbackTargets.Target target = rollbackTargets.require(state, revisionId);
    LoanerMatrixState.Pending pending = state.pending();
    if (pending != null) {
      pending.revision().setSetAsideAt(clock.instant());
    }
    LoanerGrantOutcome loaners =
        apply(
            state,
            target.revision(),
            target.matrix(),
            LoanerRowDiff.of(state.appliedMatrix().texts(), target.matrix().texts()),
            LoanerApplyMode.ROLLBACK);
    return new LoanerRollbackResultDto(
        LoanerMatrixRevisionDto.of(target.revision()), LoanerEffectDto.of(loaners));
  }

  /**
   * Applies the pending revision when it may apply, else tells the administrators when it starts
   * waiting or waits for another reason than before.
   *
   * @param state the matrix as the trigger left it
   * @param kept whether the trigger kept the pending revision just now
   * @param before why it waited before the trigger, or {@code null}
   */
  private void settle(
      @NotNull LoanerMatrixState state, boolean kept, @Nullable LoanerWaitingReason before) {
    LoanerMatrixState.Pending pending = state.pending();
    if (pending == null) {
      return;
    }
    LoanerWaitingReason reason = pending.reason();
    if (reason == null) {
      authHelper.runAsSystem(() -> apply(state, pending, LoanerApplyMode.AUTOMATIC));
      return;
    }
    if (kept || reason != before) {
      eventPublisher.publishEvent(
          LoanerMatrixNotices.waiting(
              pending.revision().getStamp(), reason, pending.matrix().openTexts(), actorSub()));
    }
  }

  /**
   * Puts the pending revision in force under the current actor.
   *
   * @param state the matrix before the apply
   * @param pending the revision to apply
   * @param mode how it comes into force
   */
  private void apply(
      @NotNull LoanerMatrixState state,
      @NotNull LoanerMatrixState.Pending pending,
      @NotNull LoanerApplyMode mode) {
    apply(state, pending.revision(), pending.matrix(), pending.diff(), mode);
  }

  /**
   * Puts a revision in force under the current actor and supersedes the waiting notice.
   *
   * @param state the matrix before the apply
   * @param revision the revision to apply
   * @param matrix its reading through the current mappings
   * @param diff the rows it adds and drops against the revision in force
   * @param mode how it comes into force
   * @return what the apply did to the members' loaners
   */
  private @NotNull LoanerGrantOutcome apply(
      @NotNull LoanerMatrixState state,
      @NotNull LoanerMatrixRevision revision,
      @NotNull ResolvedLoanerMatrix matrix,
      @NotNull LoanerRowDiff diff,
      @NotNull LoanerApplyMode mode) {
    applications.saveAndFlush(LoanerMatrixApplication.of(revision.getId(), clock.instant(), mode));
    LoanerGrantOutcome loaners =
        triggerEffects.settle(
            LoanerGrantTrigger.REVISION, ConceptMarkCause.MATRIX, marks.refresh(matrix));
    AuditDetails details =
        AuditDetails.of("mode", mode.name())
            .with("rows", revision.getRowCount())
            .with("added", diff.added().size())
            .with("dropped", diff.dropped().size());
    LoanerMatrixState.InForce previous = state.inForce();
    if (previous != null) {
      details.with("previous", previous.revision().getId());
    }
    auditRecorder.record(
        CatalogueAuditEventType.CATALOGUE_LOANER_REVISION_APPLIED,
        revision.getId(),
        revision.getStamp(),
        null,
        loaners.addTo(details));
    eventPublisher.publishEvent(LoanerMatrixNotices.applied(actorSub()));
    liveSync.loanerMatrixChanged();
    return loaners;
  }

  /**
   * Names the trigger's actor for a notice.
   *
   * @return the signed-in member, or {@code null} for the system
   */
  private @Nullable UUID actorSub() {
    return authHelper.currentUserId().orElse(null);
  }
}
