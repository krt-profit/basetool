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
 * Admits a collection from a personal holder into the order's account position through a Bank
 * deposit whose receiving custodian Bank staff select (REQ-ORDERS-069).
 */
@Component
@RequiredArgsConstructor
class JobOrderMoneyAccountCollections {
  private final JobOrderEditor editor;
  private final JobOrderMoneyAccess access;
  private final JobOrderMoneyIdentityLock identities;
  private final JobOrderMoneyHolders holderChoices;
  private final JobOrderMoneyHolderRepository holders;
  private final JobOrderMoneyDepositPositions positions;
  private final JobOrderLinkedMoneyAttemptRepository attempts;
  private final JobOrderMoneyOperationRepository operations;
  private final JobOrderLinkedMoneyCommands linked;
  private final JobOrderLinkedPaymentTerms paymentTerms;
  private final JobOrderMoneyQueries queries;
  private final JobOrderMoneyLedger ledger;
  private final TransferFeePolicy fees;

  /**
   * Submits the deposit of a holder's money into the order's account position, or recovers the
   * identical earlier submission.
   *
   * @param orderId the aUEC order
   * @param dto the collection terms with an account-only deposit selection
   * @return the waiting or booked attempt's outcome
   */
  Optional<JobOrderMoneyOutcome> move(UUID orderId, MoveJobOrderMoneyDto dto) {
    UUID operationId = dto.operationId();
    if (operationId == null) {
      throw JobOrderLinkedPaymentTerms.invalid();
    }
    var request = request(dto);
    UUID actor = access.actorId();
    UUID depositor = holders.accountFor(orderId, request.sourceId()).orElse(null);
    identities.lockAccounts(actor, depositor);
    return editor.editMoney(
        orderId, order -> moveGuarded(order, operationId, request, actor, depositor));
  }

  /**
   * Calculates the deposit of a holder's money into the order's account position without a write.
   *
   * @param orderId the aUEC order
   * @param dto the collection terms with an account-only deposit selection
   * @return the effect on the holder and the position and the expected Bank handling
   */
  JobOrderMoneyMovementPreview preview(UUID orderId, MoveJobOrderMoneyDto dto) {
    var request = request(dto);
    JobOrder order = queries.requireReadableMoneyOrder(orderId);
    var basis = basis(order, request, access.requireActiveActor());
    var rate = fees.snapshot();
    BigDecimal amount = request.amount();
    BigDecimal remaining = basis.available().subtract(amount);
    return new JobOrderMoneyMovementPreview(
        amount.toPlainString(),
        "0",
        rate.rate().toPlainString(),
        "0",
        remaining.max(BigDecimal.ZERO).toPlainString(),
        holderChoices.nameOf(basis.source()),
        null,
        "0",
        remaining.negate().max(BigDecimal.ZERO).toPlainString(),
        basis.positionBalance().add(amount).toPlainString(),
        false,
        false,
        linked.quote(
            request.bank(),
            amount,
            rate,
            paymentTerms.feeFor(JobOrderMoneyKind.COLLECTION, request.bank(), amount, rate),
            depositor(basis.source()),
            amount));
  }

  private JobOrderEditor.MoneyEdit<Optional<JobOrderMoneyOutcome>> moveGuarded(
      JobOrder order,
      UUID operationId,
      Request request,
      UUID actor,
      @Nullable UUID lockedDepositor) {
    access.requireActiveActor();
    UUID orderId = order.getId();
    var previous = attempts.findByOrderIdAndOperationIdAndActiveTrue(orderId, operationId);
    if (previous.isPresent()) {
      return accepted(order, replay(previous.orElseThrow(), request, actor));
    }
    if (operations.isRefused(orderId, operationId)
        || operations.existsByOrderIdAndOperationId(orderId, operationId)) {
      throw JobOrderLinkedMoneyAttempt.conflict();
    }
    var basis = basis(order, request, actor);
    var source = basis.source();
    if (!Objects.equals(
            holders.accountFor(orderId, request.sourceId()).orElse(null), lockedDepositor)
        || basis.available().compareTo(request.amount()) < 0) {
      throw JobOrderLinkedMoneyAttempt.conflict();
    }
    var rate = linked.observedRate(request.observedRate());
    var fee =
        paymentTerms.feeFor(JobOrderMoneyKind.COLLECTION, request.bank(), request.amount(), rate);
    var terms =
        new JobOrderLinkedMoneyAttempt.Terms(
            JobOrderMoneyKind.COLLECTION,
            Objects.requireNonNull(source.getId()),
            null,
            null,
            null,
            null,
            request.amount(),
            BigDecimal.ZERO,
            rate,
            fee.amount(),
            fee.funding(),
            request.amount(),
            true,
            null,
            positions.openId(basis.position()));
    return accepted(
        order,
        linked.submitPrepared(order, operationId, actor, terms, request.bank(), depositor(source)));
  }

  private JobOrderMoneyOutcome replay(
      JobOrderLinkedMoneyAttempt previous, Request request, UUID actor) {
    if (!actor.equals(previous.getActorId())) {
      throw new AccessDeniedException("Caller may not replay this operation.");
    }
    if (!previous.depositsIntoAccount()
        || !previous.matchesBank(request.bank())
        || previous.getKind() != JobOrderMoneyKind.COLLECTION
        || !request.sourceId().equals(previous.getHolderId())
        || previous.getAmount().compareTo(request.amount()) != 0
        || !JobOrderLinkedMoneyCommands.matchesObservedRate(
            request.observedRate(), previous.rateSnapshot())) {
      throw new BusinessConflictException("orders.money.operation.termsMismatch");
    }
    return queries.projectLinkedOutcome(previous);
  }

  private Basis basis(JobOrder order, Request request, UUID actor) {
    if (!order.getStatus().isActive() || queries.responsibilityInvalid(order)) {
      throw new BusinessConflictException("orders.money.movement.inactive");
    }
    UUID orderId = order.getId();
    JobOrderMoneyHolder source;
    try {
      source = holderChoices.requireCurrent(orderId, request.sourceId());
    } catch (JobOrderMoneyHolders.UnavailableHolderException unavailable) {
      throw unavailable.previewProblem();
    }
    if (!access.responsible(order) && !actor.equals(source.getUserId())) {
      throw new AccessDeniedException("Caller may not record this movement.");
    }
    OptimisticLock.check(
        source.getRevision(), request.sourceVersion(), JobOrderMoneyHolder.class, source.getId());
    var position =
        positions.observe(
            orderId, Objects.requireNonNull(request.bank().accountId()), request.positionVersion());
    var current = ledger.read(orderId);
    return new Basis(
        source,
        position,
        current.availableBalance(source.getId()),
        position
            .position()
            .map(held -> current.accountBalance(Objects.requireNonNull(held.getId())))
            .orElse(BigDecimal.ZERO));
  }

  private static Counterparty depositor(JobOrderMoneyHolder source) {
    return JobOrderLinkedPaymentTerms.namedDepositor(JobOrderLinkedMoneyCommands.party(source));
  }

  private static JobOrderEditor.MoneyEdit<Optional<JobOrderMoneyOutcome>> accepted(
      JobOrder order, JobOrderMoneyOutcome outcome) {
    return new JobOrderEditor.MoneyEdit<>(Optional.of(outcome), JobOrderEdit.unchanged(order));
  }

  /**
   * Validates the shape of a collection into an account position: an account-only deposit from a
   * personal holder, without a receiving holder, a requester, a commitment, new provision or a
   * depositor of the client's choosing.
   *
   * @param dto the submitted movement
   * @return the collection
   */
  private static Request request(MoveJobOrderMoneyDto dto) {
    var bank = dto.bank();
    UUID source = dto.sourceHolderId();
    if (bank == null
        || !JobOrderLinkedPaymentTerms.accountDeposit(bank)
        || !dto.bankHandling()
        || dto.kind() != JobOrderMoneyKind.COLLECTION
        || source == null
        || dto.sourceAccountHoldingId() != null
        || dto.destinationHolderId() != null
        || dto.destinationUserId() != null
        || dto.destinationName() != null
        || dto.recipientId() != null
        || dto.commitmentId() != null
        || bank.counterpartyUserId() != null
        || bank.counterpartyName() != null
        || (dto.provision() != null && WholeAuec.nonnegative(dto.provision()).signum() != 0)) {
      throw JobOrderLinkedPaymentTerms.invalid();
    }
    JobOrderLinkedPaymentTerms.validate(bank);
    return new Request(
        source,
        dto.sourceVersion(),
        dto.destinationVersion(),
        WholeAuec.positive(dto.amount()),
        dto.rate(),
        bank);
  }

  /**
   * The submitted collection and the client's observations.
   *
   * @param sourceId the personal holder whose money is paid in
   * @param sourceVersion the observed holder revision
   * @param positionVersion the observed revision of the receiving position, zero without one
   * @param amount the principal, positive whole aUEC
   * @param observedRate the fee rate the client was shown, or {@code null}
   * @param bank the account-only deposit selection
   */
  private record Request(
      UUID sourceId,
      @Nullable Long sourceVersion,
      @Nullable Long positionVersion,
      BigDecimal amount,
      @Nullable String observedRate,
      JobOrderBankSelection bank) {}

  /**
   * The current holder and position the collection moves between.
   *
   * @param source the current personal holder
   * @param position the observed receiving position
   * @param available the holder's money not bound by waiting attempts
   * @param positionBalance the position's booked balance
   */
  private record Basis(
      JobOrderMoneyHolder source,
      JobOrderMoneyDepositPositions.Basis position,
      BigDecimal available,
      BigDecimal positionBalance) {}
}
