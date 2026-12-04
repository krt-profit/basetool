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

import de.greluc.krt.profit.basetool.backend.admin.api.TransferFeePolicy;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrder;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderBankPort.Counterparty;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderBankSelection;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderStatus;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import java.math.BigDecimal;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.Nullable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

/**
 * Admits a requester return of receipts from personal holdings into an order account position the
 * member picks: a person pays it in through a Bank deposit whose receiving custodian Bank staff
 * select (REQ-ORDERS-069), a designated Bank account transfers it back (ADR-0438).
 */
@Component
@RequiredArgsConstructor
class JobOrderMoneyAccountDepositReturns {
  private final JobOrderEditor editor;
  private final JobOrderMoneyAccess access;
  private final JobOrderMoneySettlementBasis settlement;
  private final JobOrderMoneyIdentityLock identities;
  private final JobOrderMoneyRecipients recipients;
  private final JobOrderMoneyDepositPositions positions;
  private final JobOrderMoneyTargetRepository targets;
  private final JobOrderLinkedMoneyAttemptRepository attempts;
  private final JobOrderMoneyOperationRepository operations;
  private final JobOrderLinkedMoneyCommands linked;
  private final JobOrderLinkedPaymentTerms paymentTerms;
  private final JobOrderLinkedMoneyQueueImpact queueImpact;
  private final JobOrderMoneyQueries queries;
  private final JobOrderMoneyLedger ledger;
  private final TransferFeePolicy fees;

  /**
   * Submits the requester's return into the order's account position, or recovers the identical
   * earlier submission.
   *
   * @param orderId the aUEC order
   * @param dto the return terms with an account-only deposit or transfer selection
   * @return the waiting or booked attempt's outcome
   */
  Optional<JobOrderMoneyOutcome> record(UUID orderId, SettleJobOrderMoneyDto dto) {
    UUID operationId = dto.operationId();
    if (operationId == null) {
      throw JobOrderLinkedPaymentTerms.invalid();
    }
    var request = request(dto);
    UUID actor = access.actorId();
    UUID payer = recipients.accountFor(orderId, request.recipientId());
    identities.lockAccounts(actor, payer);
    return editor.editMoney(
        orderId,
        order -> queueImpact.posting(order, JobOrderMoneyKind.REQUESTER_RETURN, request.amount()),
        (order, queueLocked) ->
            recordGuarded(order, operationId, request, actor, payer, queueLocked));
  }

  /**
   * Calculates the requester's return into the order's account position without a write.
   *
   * @param orderId the aUEC order
   * @param dto the return terms with an account-only deposit or transfer selection
   * @return the effect on the requester's receipt, the position and the order's progress
   */
  JobOrderMoneyMovementPreview preview(UUID orderId, SettleJobOrderMoneyDto dto) {
    var request = request(dto);
    JobOrder order = queries.requireReadableMoneyOrder(orderId);
    var basis = basis(order, request, access.requireActiveActor());
    var rate = fees.snapshot();
    BigDecimal amount = request.amount();
    var bank = basis.bank();
    BigDecimal remaining = basis.availableReceipt().subtract(amount);
    BigDecimal delivered = basis.delivered().subtract(amount);
    return new JobOrderMoneyMovementPreview(
        amount.toPlainString(),
        "0",
        rate.rate().toPlainString(),
        "0",
        remaining.max(BigDecimal.ZERO).toPlainString(),
        basis.payer().name(),
        null,
        delivered.subtract(basis.target()).max(BigDecimal.ZERO).toPlainString(),
        remaining.negate().max(BigDecimal.ZERO).toPlainString(),
        basis.positionBalance().add(amount).toPlainString(),
        false,
        order.getStatus() == JobOrderStatus.COMPLETED && delivered.compareTo(basis.target()) < 0,
        linked.quote(
            bank,
            amount,
            rate,
            paymentTerms.feeFor(JobOrderMoneyKind.REQUESTER_RETURN, bank, amount, rate),
            basis.depositor(),
            BigDecimal.ZERO));
  }

  private JobOrderEditor.MoneyEdit<Optional<JobOrderMoneyOutcome>> recordGuarded(
      JobOrder order,
      UUID operationId,
      Request request,
      UUID actor,
      @Nullable UUID lockedPayer,
      boolean queueLocked) {
    access.requireActiveActor();
    UUID orderId = order.getId();
    var previous = attempts.findByOrderIdAndOperationIdAndActiveTrue(orderId, operationId);
    if (previous.isPresent()) {
      return result(
          order, replay(previous.orElseThrow(), request, resolvedBank(orderId, request), actor));
    }
    if (operations.isRefused(orderId, operationId)
        || operations.existsByOrderIdAndOperationId(orderId, operationId)) {
      throw JobOrderLinkedMoneyAttempt.conflict();
    }
    var basis = basis(order, request, actor);
    if (!Objects.equals(recipients.accountFor(orderId, request.recipientId()), lockedPayer)
        || basis.availableReceipt().compareTo(request.amount()) < 0
        || (!queueLocked
            && queueImpact.posting(order, JobOrderMoneyKind.REQUESTER_RETURN, request.amount()))) {
      throw JobOrderLinkedMoneyAttempt.conflict();
    }
    var bank = basis.bank();
    var rate = linked.observedRate(request.observedRate());
    var fee = paymentTerms.feeFor(JobOrderMoneyKind.REQUESTER_RETURN, bank, request.amount(), rate);
    var terms =
        new JobOrderLinkedMoneyAttempt.Terms(
            JobOrderMoneyKind.REQUESTER_RETURN,
            null,
            null,
            request.recipientId(),
            null,
            null,
            request.amount(),
            BigDecimal.ZERO,
            rate,
            fee.amount(),
            fee.funding(),
            BigDecimal.ZERO,
            JobOrderLinkedPaymentTerms.reported(bank),
            null,
            positions.openId(basis.position()));
    return result(
        order, linked.submitPrepared(order, operationId, actor, terms, bank, basis.depositor()));
  }

  private JobOrderMoneyOutcome replay(
      JobOrderLinkedMoneyAttempt previous,
      Request request,
      JobOrderBankSelection bank,
      UUID actor) {
    if (!actor.equals(previous.getActorId())) {
      throw new AccessDeniedException("Caller may not replay this operation.");
    }
    if (!previous.depositsIntoAccount()
        || !previous.matchesBank(bank)
        || previous.getKind() != JobOrderMoneyKind.REQUESTER_RETURN
        || !request.recipientId().equals(previous.getRecipientId())
        || previous.getAmount().compareTo(request.amount()) != 0
        || !JobOrderLinkedMoneyCommands.matchesObservedRate(
            request.observedRate(), previous.rateSnapshot())) {
      throw new BusinessConflictException("orders.money.operation.termsMismatch");
    }
    return queries.projectLinkedOutcome(previous);
  }

  private Basis basis(JobOrder order, Request request, UUID actor) {
    UUID orderId = order.getId();
    var designation = recipients.require(orderId, request.recipientId());
    var payer = recipients.party(designation);
    settlement.authorize(order, JobOrderMoneyKind.REQUESTER_RETURN, actor, payer.accountId());
    if (queries.responsibilityInvalid(order) || order.getStatus() == JobOrderStatus.REJECTED) {
      throw JobOrderLinkedMoneyAttempt.conflict();
    }
    if (designation.isSuperseded()) {
      throw new BusinessConflictException("orders.money.recipient.identity.changed");
    }
    var bank = resolve(request, designation.getBankAccountId());
    boolean deposit = bank.type() == JobOrderBankSelection.Type.DEPOSIT;
    if (deposit && !payer.usable()) {
      throw JobOrderLinkedPaymentTerms.invalid();
    }
    var target = targets.findById(orderId).orElseThrow();
    OptimisticLock.check(
        target.getVersion(), request.targetVersion(), JobOrderMoneyTarget.class, orderId);
    var position =
        positions.observe(
            orderId,
            Objects.requireNonNull(deposit ? bank.accountId() : bank.targetAccountId()),
            request.positionVersion());
    var current = ledger.read(orderId);
    return new Basis(
        payer,
        bank,
        deposit ? payer.payee() : null,
        position,
        current.availableForPersonalReturn(Objects.requireNonNull(designation.getId()), null),
        position
            .position()
            .map(held -> current.accountBalance(Objects.requireNonNull(held.getId())))
            .orElse(BigDecimal.ZERO),
        current.handedOver(),
        target.getAmount());
  }

  private JobOrderBankSelection resolvedBank(UUID orderId, Request request) {
    return resolve(request, recipients.require(orderId, request.recipientId()).getBankAccountId());
  }

  /**
   * Binds the submitted selection to the requester's designation: a person without a Bank account
   * deposits, a designated account transfers its receipt back to the position the member picked.
   *
   * @param request the submitted return
   * @param designated the Bank account the designation names, or {@code null} for a person
   * @return the selection the Bank receives
   * @throws de.greluc.krt.profit.basetool.backend.kernel.BadRequestException when the selection
   *     does not fit the designation
   */
  private static JobOrderBankSelection resolve(Request request, @Nullable UUID designated) {
    var bank = request.bank();
    return switch (bank.type()) {
      case DEPOSIT -> {
        if (designated != null) {
          throw JobOrderLinkedPaymentTerms.invalid();
        }
        JobOrderLinkedPaymentTerms.validate(bank);
        yield bank;
      }
      case TRANSFER -> {
        if (designated == null) {
          throw JobOrderLinkedPaymentTerms.invalid();
        }
        yield JobOrderLinkedPaymentTerms.resolveAccountTransfer(
            bank, designated, bank.targetAccountId());
      }
      case WITHDRAWAL, HOLDER_TRANSFER, AUTHORISATION -> throw JobOrderLinkedPaymentTerms.invalid();
    };
  }

  private static JobOrderEditor.MoneyEdit<Optional<JobOrderMoneyOutcome>> result(
      JobOrder order, JobOrderMoneyOutcome outcome) {
    return new JobOrderEditor.MoneyEdit<>(Optional.of(outcome), JobOrderEdit.unchanged(order));
  }

  /**
   * Validates the shape of a requester return into an account position: an account-only deposit or
   * transfer from a requester designation, without a source or receiving holder, new provision or a
   * depositor of the client's choosing.
   *
   * @param dto the submitted return
   * @return the return
   */
  private static Request request(SettleJobOrderMoneyDto dto) {
    var bank = dto.bank();
    UUID recipient = dto.recipientId();
    if (bank == null
        || !Boolean.TRUE.equals(bank.accountOnly())
        || !dto.bankHandling()
        || dto.kind() != JobOrderMoneyKind.REQUESTER_RETURN
        || recipient == null
        || dto.sourceHolderId() != null
        || dto.sourceAccountHoldingId() != null
        || dto.sourceVersion() != null
        || dto.destinationHolderId() != null
        || dto.destinationAccountHoldingId() != null
        || dto.destinationUserId() != null
        || dto.destinationName() != null
        || bank.counterpartyUserId() != null
        || bank.counterpartyName() != null
        || (dto.provision() != null && WholeAuec.nonnegative(dto.provision()).signum() != 0)) {
      throw JobOrderLinkedPaymentTerms.invalid();
    }
    return new Request(
        recipient,
        dto.destinationVersion(),
        dto.targetVersion(),
        WholeAuec.positive(dto.amount()),
        dto.rate(),
        bank);
  }

  /**
   * The submitted return and the client's observations.
   *
   * @param recipientId the returning requester designation
   * @param positionVersion the observed revision of the receiving position, zero without one
   * @param targetVersion the observed target version
   * @param amount the principal, positive whole aUEC
   * @param observedRate the fee rate the client was shown, or {@code null}
   * @param bank the account-only selection as submitted
   */
  private record Request(
      UUID recipientId,
      @Nullable Long positionVersion,
      @Nullable Long targetVersion,
      BigDecimal amount,
      @Nullable String observedRate,
      JobOrderBankSelection bank) {}

  /**
   * The current requester, position and progress the return is checked against.
   *
   * @param payer the returning requester designation
   * @param bank the selection bound to the designation
   * @param depositor the person paying a deposit in, {@code null} for a transfer back
   * @param position the observed receiving position
   * @param availableReceipt the requester's unreturned receipt from personal holdings
   * @param positionBalance the position's booked balance
   * @param delivered the order's net handover
   * @param target the order's target
   */
  private record Basis(
      JobOrderMoneyRecipients.Party payer,
      JobOrderBankSelection bank,
      @Nullable Counterparty depositor,
      JobOrderMoneyDepositPositions.Basis position,
      BigDecimal availableReceipt,
      BigDecimal positionBalance,
      BigDecimal delivered,
      BigDecimal target) {}
}
