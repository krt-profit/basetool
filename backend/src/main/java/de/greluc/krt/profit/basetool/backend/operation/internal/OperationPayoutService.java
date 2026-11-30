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

package de.greluc.krt.profit.basetool.backend.operation.internal;

import de.greluc.krt.profit.basetool.backend.admin.api.TransferFeePolicy;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.OperationAuditEventType;
import de.greluc.krt.profit.basetool.backend.identity.api.PayoutPreference;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserService;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionFinanceEntry;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionFinanceEntryRepository;
import de.greluc.krt.profit.basetool.backend.notification.api.events.OrgUnitRef;
import de.greluc.krt.profit.basetool.backend.operation.api.events.OperationNotices;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import de.greluc.krt.profit.basetool.backend.refinery.api.RefineryOrderFigures;
import de.greluc.krt.profit.basetool.backend.refinery.api.RefineryOrderFinanceReader;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Computes the operation payout breakdown and toggles the per-participant paid-out flag.
 *
 * <p>Expenses are reimbursed first, the remaining total is split by attendance share among PAYOUT
 * participants, and the in-game transfer fee from the {@code operation.transfer_fee_rate} system
 * setting is deducted from every gross payout. The paid-out toggle is audited as {@link
 * OperationAuditEventType#OPERATION_PAYOUT_TOGGLED}.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class OperationPayoutService {

  private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");
  private static final String ORPHANED_MARK_PREFIX = "orphan_";

  private final OperationRepository operationRepository;
  private final MissionFinanceEntryRepository financeEntryRepository;
  private final RefineryOrderFinanceReader refineryOrderFinanceReader;
  private final OperationPayoutStatusRepository payoutStatusRepository;
  private final UserService userService;
  private final OperationAccessPolicy operationAccessPolicy;
  private final AuthHelperService authHelperService;
  private final TransferFeePolicy transferFeePolicy;
  private final AuditRecorder auditRecorder;

  /** Publishes the payout notifications after the commit (REQ-MISSION-028). */
  private final ApplicationEventPublisher eventPublisher;

  /**
   * Proxy-backed self-reference through which {@link #setPayoutStatus} runs each attempt of {@link
   * #setPayoutStatusWithinTransaction} in its own {@code REQUIRES_NEW} transaction.
   */
  private final ObjectProvider<OperationPayoutService> self;

  /**
   * Total attempts (initial plus retries) the payout toggle makes against a concurrent writer of
   * the same row before surfacing the conflict.
   */
  private static final int MAX_PAYOUT_TOGGLE_ATTEMPTS = 3;

  /**
   * Computes the per-participant payout breakdown for the operation.
   *
   * <p>The percentage is the participant's clamped attendance time over the operation's total. The
   * payout is {@code round(personalExpenses + sharePayout − transferFee)}, rounded HALF_UP to whole
   * aUEC; the components keep two decimals. DONATE participants receive only their reimbursement.
   * Rows without an {@link OperationPayoutStatus} count as not paid out.
   *
   * @param id operation primary key
   * @return per-participant payout breakdown, sorted by participant name
   * @throws NotFoundException when no match
   */
  @NotNull
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public List<OperationPayoutDto> getOperationPayouts(@NotNull UUID id) {
    return calculatePayouts(id).rows();
  }

  private PayoutCalculation calculatePayouts(UUID id) {
    Operation operation =
        Entities.require(
            operationRepository.findWithMissionsAndParticipantsById(id), "Operation not found");

    List<UUID> missionIds = operation.getMissions().stream().map(Mission::getId).toList();
    List<MissionFinanceEntry> allEntries =
        missionIds.isEmpty() ? List.of() : financeEntryRepository.findAllByMissionIdIn(missionIds);
    List<RefineryOrderFigures> allOrders =
        missionIds.isEmpty() ? List.of() : refineryOrderFinanceReader.figuresOfMissions(missionIds);

    BigDecimal totalSum = OperationPayoutCalculator.computeTotalSum(allEntries, allOrders);
    Map<String, BigDecimal> personalExpensesByKey =
        OperationPayoutCalculator.computePersonalExpensesByParticipant(allEntries, allOrders);
    List<OperationPayoutStatus> statuses = payoutStatusRepository.findByOperationId(id);
    CalculationBasis basis = calculationBasis(statuses);

    OperationPayoutCalculator.ParticipationBreakdown breakdown =
        OperationPayoutCalculator.computeParticipationBreakdown(operation, basis.referenceTime());

    Map<String, OperationPayoutStatus> statusByKey =
        statuses.stream()
            .collect(
                Collectors.toMap(OperationPayoutStatus::getParticipantKey, Function.identity()));

    List<OperationPayoutDto> result = new ArrayList<>(breakdown.participantNames().size());
    for (Map.Entry<String, String> participant : breakdown.participantNames().entrySet()) {
      String key = participant.getKey();
      long duration = breakdown.validDurations().getOrDefault(key, 0L);
      double percentage =
          breakdown.totalDuration() > 0
              ? (double) duration / breakdown.totalDuration() * 100.0
              : 0.0;
      percentage = Math.round(percentage * 100.0) / 100.0;

      PayoutPreference pref = breakdown.preferences().getOrDefault(key, PayoutPreference.PAYOUT);
      BigDecimal personalExpenses =
          personalExpensesByKey
              .getOrDefault(key, BigDecimal.ZERO)
              .setScale(2, RoundingMode.HALF_UP);
      boolean donating = pref == PayoutPreference.DONATE;
      BigDecimal fullShare =
          totalSum
              .multiply(BigDecimal.valueOf(percentage))
              .divide(ONE_HUNDRED, 2, RoundingMode.HALF_UP);
      BigDecimal zeroShare = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
      BigDecimal shareAmount = donating ? zeroShare : fullShare;
      BigDecimal donatedAmount = donating ? fullShare : zeroShare;
      BigDecimal grossPayout = personalExpenses.add(shareAmount);
      BigDecimal transferFee =
          grossPayout.multiply(basis.feeRate()).setScale(2, RoundingMode.HALF_UP);
      BigDecimal payoutAmount = grossPayout.subtract(transferFee).setScale(0, RoundingMode.HALF_UP);

      OperationPayoutStatus status = statusByKey.get(key);
      boolean paidOut = status != null && status.isPaidOut();
      Instant paidOutAt = status != null ? status.getPaidOutAt() : null;
      String paidOutByName =
          status != null && status.getPaidOutByUser() != null
              ? status.getPaidOutByUser().getEffectiveName()
              : null;

      result.add(
          new OperationPayoutDto(
              key,
              participant.getValue(),
              percentage,
              pref,
              personalExpenses,
              shareAmount,
              donatedAmount,
              transferFee,
              payoutAmount,
              paidOut,
              paidOutAt,
              paidOutByName));
    }

    result.sort(
        Comparator.comparing(
            OperationPayoutDto::participantName,
            Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)));
    List<String> orphanedMarks =
        statuses.stream()
            .filter(OperationPayoutStatus::isPaidOut)
            .filter(status -> !breakdown.participantNames().containsKey(status.getParticipantKey()))
            .map(status -> ORPHANED_MARK_PREFIX + status.getId())
            .sorted()
            .toList();
    boolean hasPaidMarks = statuses.stream().anyMatch(OperationPayoutStatus::isPaidOut);
    return new PayoutCalculation(result, orphanedMarks, hasPaidMarks);
  }

  /** The computed rows and paid marks whose recipient no longer has a row. */
  private record PayoutCalculation(
      List<OperationPayoutDto> rows, List<String> orphanedMarks, boolean hasPaidMarks) {}

  /**
   * Returns the operation payout breakdown together with the donation total, summed from the rows'
   * {@link OperationPayoutDto#donatedAmount()}.
   *
   * @param id operation primary key
   * @return the payout rows (sorted by participant name) plus the donation total
   * @throws NotFoundException when no operation matches the id
   */
  @NotNull
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public OperationPayoutSummaryDto getOperationPayoutSummary(@NotNull UUID id) {
    PayoutCalculation calculation = calculatePayouts(id);
    List<OperationPayoutDto> payouts = restrictToOwnRowIfEscapeOnly(id, calculation.rows());
    BigDecimal totalDonations =
        payouts.stream()
            .map(OperationPayoutDto::donatedAmount)
            .reduce(BigDecimal.ZERO, BigDecimal::add)
            .setScale(2, RoundingMode.HALF_UP);
    boolean payoutInputsFrozen =
        calculation.hasPaidMarks() && operationAccessPolicy.canEditOperation(id);
    List<String> orphanedMarks = calculation.orphanedMarks();
    if (!orphanedMarks.isEmpty()
        && (!payoutInputsFrozen || !operationAccessPolicy.canClearPayout(id))) {
      orphanedMarks = List.of();
    }
    return new OperationPayoutSummaryDto(
        totalDonations, payouts, payoutInputsFrozen, orphanedMarks);
  }

  /**
   * Reduces the breakdown to the caller's own row when they can see the operation only through the
   * participant escape (ADR-0006) rather than through its org-unit scope.
   *
   * @param operationId the operation being read
   * @param payouts the full breakdown
   * @return the full list for a scope-visible caller, otherwise only the caller's own row
   */
  private List<OperationPayoutDto> restrictToOwnRowIfEscapeOnly(
      @NotNull UUID operationId, @NotNull List<OperationPayoutDto> payouts) {
    if (operationAccessPolicy.canSeeOperationLedger(operationId)) {
      return payouts;
    }
    String ownKey = authHelperService.currentUserId().map(UUID::toString).orElse(null);
    if (ownKey == null) {
      return List.of();
    }
    return payouts.stream().filter(row -> ownKey.equals(row.participantId())).toList();
  }

  /**
   * Sets the paid-out flag for one participant of an operation, recording the acting user and
   * timestamp; the status row is created on the first toggle.
   *
   * <p>Runs each attempt in its own {@code REQUIRES_NEW} transaction and retries up to {@link
   * #MAX_PAYOUT_TOGGLE_ATTEMPTS} times when a concurrent writer wins, so the last writer wins
   * without a client version.
   *
   * @param operationId operation primary key
   * @param participantKey opaque participant key produced by {@link #getOperationPayouts}
   * @param paidOut new flag value
   * @return the paid-out status block of the updated participant
   * @throws NotFoundException when the operation or the participant key cannot be resolved
   * @throws ObjectOptimisticLockingFailureException when every attempt loses the race
   */
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  public OperationPayoutStatusDto setPayoutStatus(
      @NotNull UUID operationId, @NotNull String participantKey, boolean paidOut) {
    for (int attempt = 1; attempt < MAX_PAYOUT_TOGGLE_ATTEMPTS; attempt++) {
      try {
        return self.getObject()
            .setPayoutStatusWithinTransaction(operationId, participantKey, paidOut);
      } catch (DataIntegrityViolationException | ObjectOptimisticLockingFailureException race) {
        log.debug(
            "Concurrent payout toggle race (attempt {}/{}) for operation {} — retrying",
            attempt,
            MAX_PAYOUT_TOGGLE_ATTEMPTS,
            operationId);
      }
    }
    return self.getObject().setPayoutStatusWithinTransaction(operationId, participantKey, paidOut);
  }

  /**
   * Performs one attempt of the payout toggle in its own {@code REQUIRES_NEW} transaction. Called
   * only by {@link #setPayoutStatus} through {@link #self}.
   *
   * @param operationId operation primary key
   * @param participantKey opaque participant key produced by {@link #getOperationPayouts}
   * @param paidOut new flag value
   * @return the paid-out status block of the updated participant
   * @throws NotFoundException when the operation or participant key cannot be resolved
   * @throws DataIntegrityViolationException when a concurrent writer already inserted the row
   * @throws ObjectOptimisticLockingFailureException when a concurrent writer already updated the
   *     row
   */
  @NotNull
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public OperationPayoutStatusDto setPayoutStatusWithinTransaction(
      @NotNull UUID operationId, @NotNull String participantKey, boolean paidOut) {
    operationRepository.lockPayoutCalculation(operationId);
    Operation operation =
        Entities.require(
            operationRepository.findWithMissionsAndParticipantsById(operationId),
            "Operation not found");

    Set<String> validKeys =
        OperationPayoutCalculator.computeParticipationBreakdown(operation)
            .participantNames()
            .keySet();
    boolean orphanedMark = participantKey.startsWith(ORPHANED_MARK_PREFIX);
    OperationPayoutStatus status =
        orphanedMark
            ? requireOrphanedMark(operationId, participantKey, paidOut, validKeys)
            : requireCurrentPayoutStatus(operation, participantKey, validKeys);

    final boolean wasPaidOut = status.isPaidOut();
    if (paidOut) {
      CalculationBasis basis =
          calculationBasis(payoutStatusRepository.findByOperationId(operationId));
      status.setSettlementFeeRate(basis.feeRate());
      status.setSettlementCalculatedAt(basis.referenceTime());
      status.setPaidOutAt(Instant.now());
      User actor = userService.getCurrentUser().orElse(null);
      status.setPaidOutByUser(actor);
    }

    status.setPaidOut(paidOut);
    payoutStatusRepository.save(status);
    AuditDetails details = AuditDetails.of("paidOut", paidOut);
    if (orphanedMark) {
      details.with("orphanedMark", status.getId());
    }
    auditRecorder.record(
        OperationAuditEventType.OPERATION_PAYOUT_TOGGLED,
        operationId,
        operation.getName(),
        null,
        details);

    if (!orphanedMark) {
      publishPayoutNotice(operation, participantKey, wasPaidOut, paidOut);
    }

    String paidOutByName =
        !orphanedMark && status.getPaidOutByUser() != null
            ? status.getPaidOutByUser().getEffectiveName()
            : null;
    return new OperationPayoutStatusDto(
        participantKey, status.isPaidOut(), status.getPaidOutAt(), paidOutByName);
  }

  private OperationPayoutStatus requireCurrentPayoutStatus(
      Operation operation, String participantKey, Set<String> validKeys) {
    if (!validKeys.contains(participantKey)) {
      throw new NotFoundException("Participant is not part of this operation");
    }
    return payoutStatusRepository
        .findByOperationIdAndParticipantKey(operation.getId(), participantKey)
        .orElseGet(() -> {
          OperationPayoutStatus status = new OperationPayoutStatus();
          status.setOperation(operation);
          status.setParticipantKey(participantKey);
          return status;
        });
  }

  private OperationPayoutStatus requireOrphanedMark(
      UUID operationId, String key, boolean paidOut, Set<String> validKeys) {
    if (paidOut) {
      throw new NotFoundException("Unmatched paid-out mark not found");
    }
    UUID id;
    try {
      id = UUID.fromString(key.substring(ORPHANED_MARK_PREFIX.length()));
    } catch (IllegalArgumentException _) {
      throw new NotFoundException("Unmatched paid-out mark not found");
    }
    return Entities.require(
        payoutStatusRepository
            .findByIdAndOperationIdAndPaidOutTrue(id, operationId)
            .filter(status -> !validKeys.contains(status.getParticipantKey())),
        "Unmatched paid-out mark not found");
  }

  private CalculationBasis calculationBasis(List<OperationPayoutStatus> statuses) {
    for (OperationPayoutStatus status : statuses) {
      if (status.isPaidOut()
          && status.getSettlementFeeRate() != null
          && status.getSettlementCalculatedAt() != null) {
        return new CalculationBasis(
            status.getSettlementFeeRate(), status.getSettlementCalculatedAt());
      }
    }
    return new CalculationBasis(transferFeePolicy.snapshot().rate(), Instant.now());
  }

  /** Fee and attendance inputs retained while an operation has paid-out marks. */
  private record CalculationBasis(BigDecimal feeRate, Instant referenceTime) {}

  /**
   * Tells a participant that their payout was paid out, or takes that notice back, when the mark
   * really changed (REQ-MISSION-028). A participant without an account has nobody to tell.
   *
   * @param operation the managed operation
   * @param participantKey the participant key of the payout
   * @param wasPaidOut the flag before the change
   * @param paidOut the flag after the change
   */
  private void publishPayoutNotice(
      @NotNull Operation operation,
      @NotNull String participantKey,
      boolean wasPaidOut,
      boolean paidOut) {
    if (wasPaidOut == paidOut) {
      return;
    }
    UUID recipientId = memberOf(participantKey);
    if (recipientId == null) {
      return;
    }
    if (!paidOut) {
      eventPublisher.publishEvent(OperationNotices.payoutUnmarked(operation.getId(), recipientId));
      return;
    }
    List<OperationPayoutDto> payouts = getOperationPayouts(operation.getId());
    OperationPayoutDto mine =
        payouts.stream()
            .filter(p -> participantKey.equals(p.participantId()))
            .findFirst()
            .orElse(null);
    if (mine == null) {
      return;
    }
    boolean lastOpenPayout = payouts.stream().allMatch(OperationPayoutDto::paidOut);
    eventPublisher.publishEvent(
        OperationNotices.payoutMarked(
                operation.getId(),
                operation.getName(),
                recipientId,
                mine.payoutAmount(),
                mine.donatedAmount(),
                mine.transferFee(),
                userService.currentActor(),
                lastOpenPayout)
            .inOrgUnit(subjectUnit(operation)));
  }

  /**
   * Announces a completed operation to the people who have to pay it out (REQ-MISSION-029).
   *
   * @param operation the managed operation, already completed
   */
  public void announceCompletion(@NotNull Operation operation) {
    List<OperationPayoutDto> payouts = getOperationPayouts(operation.getId());
    BigDecimal total = BigDecimal.ZERO;
    BigDecimal open = BigDecimal.ZERO;
    int paid = 0;
    for (OperationPayoutDto payout : payouts) {
      total = total.add(payout.payoutAmount());
      if (payout.paidOut()) {
        paid++;
      } else {
        open = open.add(payout.payoutAmount());
      }
    }
    int unfinished =
        (int)
            operation.getMissions().stream()
                .filter(m -> m.getActualStartTime() == null || m.getActualEndTime() == null)
                .count();
    eventPublisher.publishEvent(
        OperationNotices.completed(
            operation.getId(),
            operation.getName(),
            subjectUnit(operation),
            userService.currentActor(),
            total,
            open,
            paid,
            payouts.size(),
            unfinished));
  }

  private static @Nullable OrgUnitRef subjectUnit(Operation operation) {
    OrgUnit owner = operation.getOwningOrgUnit();
    return owner == null ? null : new OrgUnitRef(owner.getId(), owner.getKind());
  }

  /**
   * The member a payout key stands for.
   *
   * @param participantKey a participant key
   * @return the member's id, or {@code null} for a guest or a deleted account
   */
  @Nullable
  private static UUID memberOf(@NotNull String participantKey) {
    try {
      return UUID.fromString(participantKey);
    } catch (IllegalArgumentException _) {
      return null;
    }
  }
}
