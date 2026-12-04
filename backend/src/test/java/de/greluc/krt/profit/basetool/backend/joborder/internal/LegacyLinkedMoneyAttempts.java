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
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import java.math.BigDecimal;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.ApplicationContext;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Submits order Bank attempts in the holder-based forms ADR-0438 retired, through the order's own
 * submit path below its refusals, so a test reaches the confirmation, repair and reversal of an
 * attempt in one of those forms.
 *
 * <p>The Bank lets only its staff name a custodian, so the submitter is a Bank employee; one
 * without the booking right on the account raises a pending request. The caller's transaction
 * carries the submission.
 */
public final class LegacyLinkedMoneyAttempts {
  private final JobOrderRepository orders;
  private final JobOrderLinkedMoneyCommands commands;
  private final JobOrderLinkedMoneyAttemptRepository attempts;
  private final JobOrderLinkedPaymentTerms paymentTerms;
  private final TransferFeePolicy fees;
  private final AuthHelperService auth;

  /**
   * Resolves the order's submit path from the running application.
   *
   * @param context the test's application context
   */
  public LegacyLinkedMoneyAttempts(@NotNull ApplicationContext context) {
    orders = context.getBean(JobOrderRepository.class);
    commands = context.getBean(JobOrderLinkedMoneyCommands.class);
    attempts = context.getBean(JobOrderLinkedMoneyAttemptRepository.class);
    paymentTerms = context.getBean(JobOrderLinkedPaymentTerms.class);
    fees = context.getBean(TransferFeePolicy.class);
    auth = context.getBean(AuthHelperService.class);
  }

  /**
   * Submits the attempt at the configured fee rate with its fee and source binding attributed as
   * the order attributed them; the submitter becomes the attempt's actor.
   *
   * @param attempt the attempt in a retired form
   * @param submitter the authenticated Bank employee who submits it
   * @return the operation and the Bank request the attempt waits on
   */
  public @NotNull Submitted submit(@NotNull Attempt attempt, @NotNull Authentication submitter) {
    SecurityContext previous = SecurityContextHolder.getContext();
    SecurityContext current = SecurityContextHolder.createEmptyContext();
    current.setAuthentication(submitter);
    SecurityContextHolder.setContext(current);
    try {
      UUID actor = auth.currentUserId().orElseThrow();
      JobOrder order = orders.findById(attempt.orderId()).orElseThrow();
      JobOrderBankSelection bank = attempt.bank();
      JobOrderLinkedPaymentTerms.validate(bank);
      var rate = fees.snapshot();
      var fee = paymentTerms.feeFor(attempt.kind(), bank, attempt.amount(), rate);
      boolean provision = attempt.kind() == JobOrderMoneyKind.PROVISION;
      var terms =
          new JobOrderLinkedMoneyAttempt.Terms(
              attempt.kind(),
              attempt.holderId(),
              null,
              attempt.recipientId(),
              null,
              selection(attempt),
              attempt.amount(),
              provision ? attempt.amount() : BigDecimal.ZERO,
              rate,
              fee.amount(),
              fee.funding(),
              provision ? BigDecimal.ZERO : attempt.amount().add(fee.orderFee()),
              JobOrderLinkedPaymentTerms.reported(bank));
      UUID operation = UUID.randomUUID();
      commands.submitPrepared(order, operation, actor, terms, bank, attempt.counterparty());
      var submitted =
          attempts.findByOrderIdAndOperationIdAndActiveTrue(order.getId(), operation).orElseThrow();
      return new Submitted(operation, submitted.getRequestId());
    } finally {
      SecurityContextHolder.setContext(previous);
    }
  }

  private static JobOrderMoneySelection selection(Attempt attempt) {
    String beneficiary = attempt.beneficiary();
    return beneficiary == null
        ? new JobOrderMoneySelection(JobOrderMoneySelection.Kind.EXISTING, attempt.holderId(), null)
        : new JobOrderMoneySelection(JobOrderMoneySelection.Kind.ACCOUNTLESS, null, beneficiary);
  }

  /**
   * One order Bank attempt in a retired holder-based form.
   *
   * @param orderId the order
   * @param kind the order effect
   * @param holderId the personal holder the attempt pays from, or receives a provision on
   * @param recipientId the requester designation a handover reaches, or {@code null}
   * @param beneficiary the accountless beneficiary a settlement pays, or {@code null}
   * @param amount the principal in whole aUEC
   * @param bank the Bank selection naming the custodians
   * @param counterparty the payee or depositor the Bank records, or {@code null} for a transfer
   */
  public record Attempt(
      @NotNull UUID orderId,
      @NotNull JobOrderMoneyKind kind,
      @NotNull UUID holderId,
      @Nullable UUID recipientId,
      @Nullable String beneficiary,
      @NotNull BigDecimal amount,
      @NotNull JobOrderBankSelection bank,
      @Nullable Counterparty counterparty) {}

  /**
   * The submitted attempt's identities.
   *
   * @param operationId the logical operation the order reports the attempt under
   * @param requestId the Bank request the attempt waits on, or {@code null} once booked directly
   */
  public record Submitted(@NotNull UUID operationId, @Nullable UUID requestId) {}
}
