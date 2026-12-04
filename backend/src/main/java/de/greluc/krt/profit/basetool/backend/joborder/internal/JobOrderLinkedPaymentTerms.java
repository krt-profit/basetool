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
import de.greluc.krt.profit.basetool.backend.admin.api.TransferFeePolicy.RateSnapshot;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderBankPort.Counterparty;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderBankPort.PayoutFeeBearer;
import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderBankSelection;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.HandleAnonymisation;
import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Normalizes selected Bank terms and attributes the reported game fee once. */
@Component
@RequiredArgsConstructor
class JobOrderLinkedPaymentTerms {
  private final TransferFeePolicy fees;

  static boolean reported(JobOrderBankSelection bank) {
    return switch (bank.type()) {
      case DEPOSIT, HOLDER_TRANSFER -> true;
      case AUTHORISATION -> false;
      case TRANSFER, WITHDRAWAL -> Boolean.TRUE.equals(bank.paymentReported());
    };
  }

  static @Nullable String normalizedCounterparty(JobOrderBankSelection bank) {
    return StringNormalization.trimToNull(bank.counterpartyName());
  }

  /**
   * Tells whether a selection deposits money from outside the Bank into an order account position,
   * leaving the receiving custodian to the confirming Bank employee.
   *
   * @param bank the submitted selection, or {@code null} without Bank handling
   * @return whether the selection is an account-only deposit
   */
  static boolean accountDeposit(@Nullable JobOrderBankSelection bank) {
    return bank != null
        && Boolean.TRUE.equals(bank.accountOnly())
        && bank.type() == JobOrderBankSelection.Type.DEPOSIT;
  }

  /**
   * Tells whether a provision selection books onto the order's own Bank account position: an
   * account-only deposit or authorisation. An account-only withdrawal pays a personal holder.
   *
   * @param bank the submitted selection
   * @return whether the provision credits an order account position
   */
  static boolean providesOntoAccount(JobOrderBankSelection bank) {
    return Boolean.TRUE.equals(bank.accountOnly())
        && bank.type() != JobOrderBankSelection.Type.WITHDRAWAL;
  }

  /**
   * Requires a depositor the Bank can name: a member account or a written name that is not reserved
   * for an erased handle.
   *
   * @param depositor the order party who pays the money in
   * @return the same depositor
   * @throws BadRequestException when the party has neither
   */
  static Counterparty namedDepositor(Counterparty depositor) {
    String name = StringNormalization.trimToNull(depositor.name());
    if (depositor.userId() == null && (name == null || HandleAnonymisation.isReserved(name))) {
      throw invalid();
    }
    return depositor;
  }

  static void validate(JobOrderBankSelection bank) {
    if (Boolean.TRUE.equals(bank.accountOnly())) {
      validateAccountOnly(bank);
      return;
    }
    JobOrderBankSelection.Type type = bank.type();
    if (type == null
        || bank.custodianId() == null
        || (type == JobOrderBankSelection.Type.HOLDER_TRANSFER) != (bank.accountId() == null)
        || (type == JobOrderBankSelection.Type.TRANSFER) != (bank.targetAccountId() != null)
        || (type == JobOrderBankSelection.Type.TRANSFER
                || type == JobOrderBankSelection.Type.HOLDER_TRANSFER)
            != (bank.targetCustodianId() != null)
        || ((type == JobOrderBankSelection.Type.TRANSFER
                || type == JobOrderBankSelection.Type.WITHDRAWAL)
            && bank.paymentReported() == null)
        || (bank.paymentReported() != null && bank.paymentReported() != reported(bank))
        || (type != JobOrderBankSelection.Type.DEPOSIT
            && (bank.counterpartyName() != null
                || bank.counterpartyUserId() != null
                || bank.orderFundedDepositFee() != null))) {
      throw invalid();
    }
  }

  private static void validateAccountOnly(JobOrderBankSelection bank) {
    var type = bank.type();
    if (type == null
        || bank.accountId() == null
        || bank.custodianId() != null
        || bank.targetCustodianId() != null
        || bank.orderFundedDepositFee() != null
        || type == JobOrderBankSelection.Type.HOLDER_TRANSFER
        || (type == JobOrderBankSelection.Type.TRANSFER) != (bank.targetAccountId() != null)
        || bank.accountId().equals(bank.targetAccountId())
        || (type != JobOrderBankSelection.Type.DEPOSIT
            && (bank.counterpartyName() != null || bank.counterpartyUserId() != null))
        || !accountOnlyPaymentReport(type, bank.paymentReported())) {
      throw invalid();
    }
  }

  private static boolean accountOnlyPaymentReport(
      JobOrderBankSelection.Type type, @Nullable Boolean reported) {
    return switch (type) {
      case DEPOSIT -> !Boolean.FALSE.equals(reported);
      case WITHDRAWAL -> Boolean.TRUE.equals(reported);
      case TRANSFER, AUTHORISATION, HOLDER_TRANSFER -> !Boolean.TRUE.equals(reported);
    };
  }

  static JobOrderBankSelection resolveAccountTransfer(
      JobOrderBankSelection bank, @Nullable UUID source, @Nullable UUID destination) {
    if (destination == null
        || (bank.targetAccountId() != null && !destination.equals(bank.targetAccountId()))) {
      throw invalid();
    }
    return resolveAccounts(bank, source, destination);
  }

  /**
   * Binds an account payout to the Bank account of the order position it is paid from.
   *
   * @param bank the submitted account-only withdrawal
   * @param source the Bank account of the paying order position
   * @return the selection naming that account
   * @throws BadRequestException when the position has no account or the selection names another
   */
  static JobOrderBankSelection resolveAccountWithdrawal(
      JobOrderBankSelection bank, @Nullable UUID source) {
    return resolveAccounts(bank, source, null);
  }

  /**
   * Binds a handover deposit from a personal holder to the Bank account its designation names.
   *
   * @param bank the submitted account-only deposit
   * @param designated the Bank account of the receiving designation
   * @return the selection naming that account
   * @throws BadRequestException when the designation has no account or the selection names another
   */
  static JobOrderBankSelection resolveAccountDeposit(
      JobOrderBankSelection bank, @Nullable UUID designated) {
    return resolveAccounts(bank, designated, null);
  }

  private static JobOrderBankSelection resolveAccounts(
      JobOrderBankSelection bank, @Nullable UUID source, @Nullable UUID destination) {
    if (source == null || (bank.accountId() != null && !source.equals(bank.accountId()))) {
      throw invalid();
    }
    var resolved =
        new JobOrderBankSelection(
            bank.type(),
            bank.accountOnly(),
            source,
            bank.custodianId(),
            destination,
            bank.targetCustodianId(),
            bank.paymentReported(),
            bank.orderFundedDepositFee(),
            bank.counterpartyUserId(),
            bank.counterpartyName(),
            bank.justification());
    validate(resolved);
    return resolved;
  }

  static Counterparty depositor(JobOrderBankSelection bank) {
    String name = normalizedCounterparty(bank);
    if ((bank.counterpartyUserId() == null) == (name == null)
        || (name != null && HandleAnonymisation.isReserved(name))) {
      throw invalid();
    }
    return new Counterparty(bank.counterpartyUserId(), name);
  }

  Fee feeFor(
      JobOrderMoneyKind kind, JobOrderBankSelection bank, BigDecimal amount, RateSnapshot rate) {
    if (!reported(bank)) {
      return new Fee(BigDecimal.ZERO, JobOrderMoneyFeeFunding.NONE);
    }
    JobOrderMoneyFeeFunding funding =
        switch (bank.type()) {
          case HOLDER_TRANSFER -> JobOrderMoneyFeeFunding.KRT;
          case DEPOSIT ->
              Boolean.TRUE.equals(bank.orderFundedDepositFee())
                  ? JobOrderMoneyFeeFunding.ORDER
                  : JobOrderMoneyFeeFunding.DEPOSITOR;
          case WITHDRAWAL -> {
            if (kind == JobOrderMoneyKind.PROVISION) {
              yield JobOrderMoneyFeeFunding.BANK_SOURCE;
            }
            yield Boolean.TRUE.equals(bank.accountOnly())
                ? JobOrderMoneyFeeFunding.KRT
                : JobOrderMoneyFeeFunding.ORDER;
          }
          case TRANSFER -> JobOrderMoneyFeeFunding.ORDER;
          case AUTHORISATION -> throw invalid();
        };
    return new Fee(fees.feeOn(amount, rate), funding);
  }

  /**
   * Names the account that bears the game fee of an account-only withdrawal.
   *
   * @param bank the submitted selection
   * @param funding the fee funding {@link #feeFor} attributed to it
   * @return the fee bearer, or {@code null} when the selection is not an account-only withdrawal
   * @throws IllegalStateException when an account-only withdrawal carries a funding no account
   *     bears
   */
  static @Nullable PayoutFeeBearer payoutFeeBearer(
      JobOrderBankSelection bank, JobOrderMoneyFeeFunding funding) {
    if (!Boolean.TRUE.equals(bank.accountOnly())
        || bank.type() != JobOrderBankSelection.Type.WITHDRAWAL) {
      return null;
    }
    return switch (funding) {
      case KRT -> PayoutFeeBearer.KRT;
      case BANK_SOURCE -> PayoutFeeBearer.PAYING_ACCOUNT;
      case NONE, ORDER, DEPOSITOR ->
          throw new IllegalStateException("An account payout fee needs an account to bear it");
    };
  }

  static BadRequestException invalid() {
    return new BadRequestException("orders.money.bank.termsInvalid");
  }

  /** A calculated game fee with its sole funding source. */
  record Fee(BigDecimal amount, JobOrderMoneyFeeFunding funding) {
    BigDecimal orderFee() {
      return funding == JobOrderMoneyFeeFunding.ORDER ? amount : BigDecimal.ZERO;
    }
  }
}
