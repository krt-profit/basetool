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
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Books a confirmed deposit from outside the Bank on the order's account position. */
@Component
@RequiredArgsConstructor
class JobOrderMoneyAccountDepositPosting {
  private final JobOrderMoneyAccountHoldingRepository holdings;
  private final JobOrderMoneyHolderRepository holders;
  private final JobOrderMoneyOperationRepository operations;
  private final JobOrderMoneyRecipients recipients;
  private final JobOrderMoneyTargetRepository targets;
  private final JobOrderMoneyLedger ledger;
  private final JobOrderService lifecycle;
  private final JobOrderMoneyEffects effects;

  /**
   * Books a confirmed deposit: a collection debits its personal holder and a requester return the
   * requester's personal receipt, and both credit the order's account position by the principal.
   *
   * @param order the order under the prepared guard
   * @param attempt the confirmed deposit
   * @param actor the Bank staff member who confirmed it
   * @return the audited order edit
   * @throws de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException when the source
   *     does not cover the principal at confirmation or the position is gone
   */
  JobOrderEdit post(JobOrder order, JobOrderLinkedMoneyAttempt attempt, UUID actor) {
    UUID orderId = order.getId();
    var position =
        holdings
            .findByOrderIdAndId(
                orderId, Objects.requireNonNull(attempt.getDestinationAccountHoldingId()))
            .orElseThrow(JobOrderLinkedMoneyAttempt::conflict);
    var current = ledger.read(orderId);
    boolean returning = attempt.getKind() == JobOrderMoneyKind.REQUESTER_RETURN;
    UUID payer =
        returning
            ? returningRequester(orderId, attempt, current)
            : collectingHolder(attempt, current);
    var fact =
        operations.saveAndFlush(
            JobOrderMoneyOperation.accountDeposit(
                orderId,
                attempt.getOperationId(),
                attempt.getHolderId(),
                attempt.getActorId(),
                attempt.getKind(),
                attempt.getRecipientId(),
                Objects.requireNonNull(position.getId()),
                attempt.getAmount(),
                attempt.getRate()));
    position.recordChange();
    boolean started = !returning && order.getStatus() == JobOrderStatus.OPEN;
    boolean reopens =
        returning
            && order.getStatus() == JobOrderStatus.COMPLETED
            && targets
                    .amountFor(orderId)
                    .orElseThrow()
                    .compareTo(current.handedOver().subtract(attempt.getAmount()))
                > 0;
    if (reopens) {
      lifecycle.reopenUnderfulfilledMoneyOrder(order);
    } else if (started) {
      JobOrderService.changeLifecycle(order, JobOrderStatus.IN_PROGRESS);
    }
    effects.movementRecorded(order, fact, payer, null, actor, started || reopens, false);
    return JobOrderEdit.audited(
        order,
        JobOrderAuditEventType.JOB_ORDER_MONEY_MOVED,
        AuditDetails.of("operationId", attempt.getOperationId())
            .with("kind", attempt.getKind())
            .with("amount", attempt.getAmount())
            .with("fee", BigDecimal.ZERO)
            .with("provision", BigDecimal.ZERO)
            .with("attemptId", attempt.getId()));
  }

  private @Nullable UUID collectingHolder(
      JobOrderLinkedMoneyAttempt attempt, JobOrderMoneyLedger.Ledger current) {
    var holder =
        holders
            .findById(attempt.personalHolderId())
            .orElseThrow(JobOrderLinkedMoneyAttempt::conflict);
    if (current
            .availableBalance(holder.getId(), attempt.getId())
            .compareTo(attempt.getSourceBinding())
        < 0) {
      throw JobOrderLinkedMoneyAttempt.conflict();
    }
    holder.recordChange();
    return holder.getUserId();
  }

  private @Nullable UUID returningRequester(
      UUID orderId, JobOrderLinkedMoneyAttempt attempt, JobOrderMoneyLedger.Ledger current) {
    UUID recipientId = Objects.requireNonNull(attempt.getRecipientId());
    if (current
            .availableForPersonalReturn(recipientId, attempt.getId())
            .compareTo(attempt.getAmount())
        < 0) {
      throw JobOrderLinkedMoneyAttempt.conflict();
    }
    return recipients.accountFor(orderId, recipientId);
  }
}
