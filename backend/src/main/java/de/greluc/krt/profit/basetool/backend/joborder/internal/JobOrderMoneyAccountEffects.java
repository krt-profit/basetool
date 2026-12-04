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

package de.greluc.krt.profit.basetool.backend.joborder.internal;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.JobOrderAuditEventType;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrder;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderStatus;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Applies account-backed effects to the common order ledger under its prepared guard. */
@Component
@RequiredArgsConstructor
class JobOrderMoneyAccountEffects {
  private final JobOrderMoneyAccountHoldingRepository holdings;
  private final JobOrderMoneyOperationRepository operations;
  private final JobOrderMoneyCorrectionEntryRepository corrections;
  private final JobOrderMoneyCommitmentCredit credits;
  private final JobOrderMoneyLedger ledger;
  private final JobOrderMoneyTargetRepository targets;
  private final JobOrderService lifecycle;
  private final JobOrderMoneyEffects effects;

  void updateBinding(JobOrderLinkedMoneyAttempt attempt) {
    position(attempt).recordChange();
  }

  JobOrderEdit post(JobOrder order, JobOrderLinkedMoneyAttempt attempt) {
    UUID orderId = order.getId();
    var position = position(attempt);
    UUID positionId = Objects.requireNonNull(position.getId());
    boolean delivers = attempt.getKind().delivers();
    boolean returning = attempt.getKind() == JobOrderMoneyKind.REQUESTER_RETURN;
    if (delivers || returning) {
      var current = ledger.read(orderId);
      BigDecimal available =
          returning
              ? current.availableForAccountReturn(
                  positionId, Objects.requireNonNull(attempt.getRecipientId()), attempt.getId())
              : current.availableAccountBalance(positionId, attempt.getId());
      if (available.compareTo(attempt.getAmount()) < 0) {
        throw JobOrderLinkedMoneyAttempt.conflict();
      }
    }
    operations.saveAndFlush(operation(attempt, orderId, positionId));
    if (attempt.getCommitmentId() != null) {
      credits.recordDelayedProvision(
          order, attempt.getOperationId(), attempt.getCommitmentId(), attempt.getAmount());
    }
    position.recordChange();
    boolean started = !returning && order.getStatus() == JobOrderStatus.OPEN;
    boolean reopens =
        returning
            && order.getStatus() == JobOrderStatus.COMPLETED
            && !targetMet(orderId, ledger.delivered(orderId));
    boolean completes =
        delivers && order.getStatus().isActive() && targetMet(orderId, ledger.delivered(orderId));
    if (completes) {
      lifecycle.completeJobOrderWithinTransaction(order);
    } else if (reopens) {
      lifecycle.reopenUnderfulfilledMoneyOrder(order);
    } else if (started) {
      JobOrderService.changeLifecycle(order, JobOrderStatus.IN_PROGRESS);
    }
    effects.accountMoneyChanged(order, started || completes || reopens);
    return JobOrderEdit.audited(
        order,
        delivers || returning
            ? JobOrderAuditEventType.JOB_ORDER_MONEY_MOVED
            : JobOrderAuditEventType.JOB_ORDER_MONEY_PROVIDED,
        AuditDetails.of("operationId", attempt.getOperationId())
            .with("attemptId", attempt.getId())
            .with("kind", attempt.getKind())
            .with("amount", attempt.getAmount()));
  }

  void reverse(JobOrder order, JobOrderLinkedMoneyAttempt attempt, UUID actor) {
    UUID orderId = order.getId();
    var position =
        holdings
            .findByOrderIdAndId(orderId, Objects.requireNonNull(attempt.accountPositionId()))
            .orElseThrow(JobOrderLinkedMoneyAttempt::conflict);
    var current = ledger.read(orderId);
    var original =
        operations
            .findByOrderIdAndOperationId(orderId, attempt.getOperationId())
            .orElseThrow(JobOrderLinkedMoneyAttempt::conflict);
    UUID correctionId = UUID.randomUUID();
    var entry =
        new JobOrderMoneyCorrectionEntry(
            orderId,
            correctionId,
            original.getOperationId(),
            current.effective(original),
            new JobOrderMoneyAmounts(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));
    var revised = current.revised(List.of(entry));
    if (!revised.nonnegativeAvailable()) {
      throw JobOrderLinkedMoneyAttempt.conflict();
    }
    operations.saveAndFlush(
        JobOrderMoneyOperation.accountOperation(
            orderId,
            correctionId,
            Objects.requireNonNull(position.getId()),
            actor,
            null,
            JobOrderMoneyKind.CORRECTION,
            null,
            BigDecimal.ZERO));
    corrections.save(entry);
    position.recordChange();
    boolean met = targetMet(orderId, revised.handedOver());
    boolean reopens = order.getStatus() == JobOrderStatus.COMPLETED && !met;
    boolean completes =
        original.getKind() == JobOrderMoneyKind.REQUESTER_RETURN
            && order.getStatus().isActive()
            && met;
    if (reopens) {
      lifecycle.reopenUnderfulfilledMoneyOrder(order);
    } else if (completes) {
      lifecycle.completeJobOrderWithinTransaction(order);
    }
    effects.accountMoneyChanged(order, reopens || completes);
  }

  /**
   * Builds the booked operation of a confirmed account attempt: a payout to a person carries the
   * Bank handling and the attempt's fee terms, every other kind the plain account fact.
   *
   * @param attempt the confirmed attempt
   * @param orderId the attempt's order
   * @param positionId the order's position the attempt books on
   * @return the operation to save
   */
  private static JobOrderMoneyOperation operation(
      JobOrderLinkedMoneyAttempt attempt, UUID orderId, UUID positionId) {
    return attempt.getKind() == JobOrderMoneyKind.HANDOVER
        ? JobOrderMoneyOperation.accountPayout(
            orderId,
            attempt.getOperationId(),
            positionId,
            attempt.getActorId(),
            Objects.requireNonNull(attempt.getRecipientId()),
            attempt.getAmount(),
            attempt.getRate(),
            attempt.orderFee())
        : JobOrderMoneyOperation.accountOperation(
            orderId,
            attempt.getOperationId(),
            positionId,
            attempt.getActorId(),
            attempt.getCommitmentId(),
            attempt.getKind(),
            attempt.getRecipientId(),
            attempt.getAmount());
  }

  private boolean targetMet(UUID orderId, BigDecimal delivered) {
    return delivered.compareTo(targets.amountFor(orderId).orElseThrow()) >= 0;
  }

  private JobOrderMoneyAccountHolding position(JobOrderLinkedMoneyAttempt attempt) {
    return holdings
        .findByOrderIdAndId(
            attempt.getOrderId(), Objects.requireNonNull(attempt.getAccountHoldingId()))
        .orElseThrow(JobOrderLinkedMoneyAttempt::conflict);
  }
}
