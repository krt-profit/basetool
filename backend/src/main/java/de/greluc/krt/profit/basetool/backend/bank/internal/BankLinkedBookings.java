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

package de.greluc.krt.profit.basetool.backend.bank.internal;

import de.greluc.krt.profit.basetool.backend.bank.api.BankBookingRequestType;
import de.greluc.krt.profit.basetool.backend.bank.api.BankLinkedOutcome;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.HandleAnonymisation;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;

/** Executes normalized linked terms through the Bank ledger or debit-equivalent authority. */
@Service
@RequiredArgsConstructor
class BankLinkedBookings {
  private final BankLedgerService ledger;
  private final BankCounterparties counterparties;
  private final BankPostingWriter writer;
  private final BankBookingGuards guards;
  private final BankDirectBookingNotifier notifier;
  private final BankAuditService audit;
  private final BankLinkedAttemptRepository attempts;

  /**
   * Acquires posting or coverage accounts before the final confirmation authority check.
   *
   * @param request the locked linked request
   */
  void lockConfirmationAccounts(@NotNull BankBookingRequest request) {
    if (request.getType() == BankBookingRequestType.HOLDER_TRANSFER) {
      ledger.lockCartelFeeAccount(Objects.requireNonNull(request.getLinkedFee()));
      return;
    }
    UUID feeAccount =
        Objects.requireNonNull(request.getLinkedAttempt()).isCartelBearsWithdrawalFee()
            ? ledger.cartelFeeAccountId(Objects.requireNonNull(request.getLinkedFee()))
            : null;
    Stream.concat(
            Stream.of(request.getAccount(), request.getTargetAccount())
                .filter(Objects::nonNull)
                .map(BankAccount::getId),
            Stream.ofNullable(feeAccount))
        .distinct()
        .sorted(BankPostingWriter.ACCOUNT_ID_ORDER)
        .forEach(writer::lockAccount);
  }

  /**
   * Executes the submitted terms with the custodians displayed on the request.
   *
   * @param request the locked request
   * @param holderId the selected or echoed custodian, when required
   * @param destinationHolderId the echoed destination holder
   * @param staffNote the private staff note
   * @param actor the authenticated confirming employee
   * @return the confirmed linked effect and its recorded custodian
   */
  @NotNull
  Confirmed confirm(
      @NotNull BankBookingRequest request,
      @Nullable UUID holderId,
      @Nullable UUID destinationHolderId,
      @Nullable String staffNote,
      @NotNull UUID actor) {
    BankHolder holder = confirmationHolder(request, holderId);
    BankHolder destination = request.getRequestedTargetHolder();
    if (!Objects.equals(destination == null ? null : destination.getId(), destinationHolderId)) {
      throw new BadRequestException("Confirmation must use the submitted Bank custodians");
    }
    CounterpartySnapshot counterparty = linkedCounterparty(request);
    BankLinkedAttemptRecord attempt = Objects.requireNonNull(request.getLinkedAttempt());
    BankLinkedBooking terms =
        new BankLinkedBooking(
            request.getType(),
            request.getAccount(),
            request.getTargetAccount(),
            holder,
            destination,
            counterparty,
            request.getAmount(),
            request.getNote(),
            request.getJustification(),
            request.confirmerSelectsCustodian(),
            attempt.isCartelBearsWithdrawalFee());
    var outcome = execute(attempt, terms, actor, staffNote, false);
    return new Confirmed(outcome, holder);
  }

  private @Nullable BankHolder confirmationHolder(
      BankBookingRequest request, @Nullable UUID selected) {
    BankHolder fixed = request.getRequestedHolder();
    if (fixed != null) {
      if (!fixed.getId().equals(selected)) {
        throw new BadRequestException("Confirmation must use the submitted Bank custodian");
      }
      return fixed;
    }
    if (request.confirmerSelectsCustodian()) {
      if (selected == null) {
        throw new BadRequestException("The Bank custodian is required");
      }
      BankHolder holder = writer.requireHolder(selected);
      guards.requireActiveHolder(holder);
      return holder;
    }
    if (selected != null) {
      throw new BadRequestException("This account-only request does not select a Bank custodian");
    }
    return null;
  }

  /** A confirmed effect and the Bank custodian recorded by that decision, when applicable. */
  record Confirmed(@NotNull BankLinkedOutcome outcome, @Nullable BankHolder holder) {}

  /**
   * Revalidates the frozen counterparty without substituting the applicant or another unit.
   *
   * @param request the linked request
   * @return the frozen actual party, if required
   */
  @Nullable
  private CounterpartySnapshot linkedCounterparty(@NotNull BankBookingRequest request) {
    CounterpartySnapshot snapshot = storedCounterparty(request);
    if (snapshot == null || request.getType() == BankBookingRequestType.DEPOSIT) {
      return snapshot;
    }
    String handle = snapshot.handle();
    UUID member = snapshot.userId();
    UUID unit = snapshot.orgUnitId();
    if (HandleAnonymisation.isAnonymised(handle)
        || (unit == null && snapshot.orgUnitName() != null)) {
      throw new BadRequestException("The submitted Bank counterparty is no longer available");
    }
    counterparties.resolve(member, member == null ? handle : null, unit);
    return snapshot;
  }

  /** Reads the trusted counterparty snapshot of a locked linked request. */
  static @Nullable CounterpartySnapshot storedCounterparty(@NotNull BankBookingRequest request) {
    String handle = request.getCounterpartyHandle();
    return handle == null
        ? null
        : new CounterpartySnapshot(
            request.getCounterpartyUserId(),
            handle,
            request.getCounterpartyOrgUnitId(),
            request.getCounterpartyOrgUnitName());
  }

  /**
   * Books or authorises the fixed terms in the enclosing Bank decision transaction.
   *
   * @param attempt the stored linked attempt
   * @param terms the normalized Bank terms
   * @param actor the current Bank actor
   * @param staffNote the employee's private note
   * @param direct whether to publish existing direct booking notices
   * @return the final effect
   */
  @NotNull
  BankLinkedOutcome execute(
      @NotNull BankLinkedAttemptRecord attempt,
      @NotNull BankLinkedBooking terms,
      @NotNull UUID actor,
      @Nullable String staffNote,
      boolean direct) {
    validateParties(terms, attempt.isSamePlayer());
    if (terms.type() == BankBookingRequestType.AUTHORISATION) {
      UUID accountId = Objects.requireNonNull(terms.account()).getId();
      ledger.authorise(accountId, terms.amount(), terms.justification());
      BankHolder holder = terms.holder();
      attempts.recordAuthorisation(
          attempt.getId(),
          accountId,
          holder == null ? null : holder.getId(),
          terms.amount(),
          actor);
      audit.record(
          BankAuditEventType.FUNDS_AUTHORISED,
          accountId,
          null,
          null,
          "Authorisation " + attempt.getId() + " for " + terms.amount().toPlainString() + " aUEC");
      if (direct) {
        notifier.fundsAuthorised(
            attempt.getId(), Objects.requireNonNull(terms.account()), terms.amount());
      }
      return new BankLinkedOutcome.Authorised(attempt.getId());
    }
    BankTransactionDto transaction = post(attempt, terms, staffNote, direct);
    attempt.setTransactionId(transaction.id());
    return new BankLinkedOutcome.Posted(transaction.id());
  }

  /**
   * Checks that frozen custody and any same-player classification remain valid.
   *
   * @param terms the normalized Bank terms
   * @param samePlayer whether the payment is a same-player purpose change
   */
  void validateParties(@NotNull BankLinkedBooking terms, boolean samePlayer) {
    BankHolder holder = terms.holder();
    if (holder == null) {
      return;
    }
    UUID holderUserId = registeredUserId(holder);
    if (terms.targetHolder() != null) {
      UUID targetUserId = registeredUserId(terms.targetHolder());
      if (samePlayer != holderUserId.equals(targetUserId)) {
        throw new BadRequestException("The submitted game transfer does not match the custodians");
      }
    }
    CounterpartySnapshot party = terms.counterparty();
    if (terms.type() == BankBookingRequestType.WITHDRAWAL
        && samePlayer != (party != null && holderUserId.equals(party.userId()))) {
      throw new BadRequestException("The submitted game transfer does not match the payee");
    }
  }

  /**
   * Resolves the linked custodian's registered identity.
   *
   * @param holder the Bank custodian
   * @return the registered member id
   */
  @NotNull
  private static UUID registeredUserId(@NotNull BankHolder holder) {
    if (holder.getUser() == null) {
      throw new BadRequestException("Linked custody requires a registered Bank holder");
    }
    return holder.getUser().getId();
  }

  /**
   * Applies a posting using the already validated terms.
   *
   * @param attempt the frozen fee record
   * @param terms the Bank terms
   * @param staffNote the private staff note
   * @param direct whether direct booking notices apply
   * @return the resulting transaction
   */
  @NotNull
  private BankTransactionDto post(
      @NotNull BankLinkedAttemptRecord attempt,
      @NotNull BankLinkedBooking terms,
      @Nullable String staffNote,
      boolean direct) {
    return switch (terms.type()) {
      case DEPOSIT ->
          ledger.bookLinkedDeposit(
              new BankDepositRequest(
                  Objects.requireNonNull(terms.account()).getId(),
                  Objects.requireNonNull(terms.holder()).getId(),
                  terms.amount(),
                  terms.note(),
                  staffNote,
                  false,
                  null,
                  null,
                  null,
                  null),
              Objects.requireNonNull(terms.counterparty()));
      case WITHDRAWAL -> {
        CounterpartySnapshot party = Objects.requireNonNull(terms.counterparty());
        BankWithdrawalRequest request =
            new BankWithdrawalRequest(
                Objects.requireNonNull(terms.account()).getId(),
                Objects.requireNonNull(terms.holder()).getId(),
                terms.amount(),
                terms.note(),
                terms.justification(),
                staffNote,
                party.userId(),
                party.orgUnitId(),
                false,
                null);
        BankTransactionDto booked =
            terms.cartelBearsWithdrawalFee()
                ? ledger.bookLinkedAccountWithdrawal(request, party, attempt.getFee())
                : ledger.bookLinkedWithdrawal(request, party, attempt.getFee());
        if (direct) {
          notifier.withdrawalBooked(request, booked, !attempt.isSamePlayer(), booked.id());
        }
        yield booked;
      }
      case TRANSFER -> {
        if (terms.holder() == null) {
          BankAccount source = Objects.requireNonNull(terms.account());
          BankTransactionDto booked =
              ledger.bookLinkedAccountTransfer(
                  source,
                  Objects.requireNonNull(terms.target()),
                  terms.amount(),
                  terms.note(),
                  terms.justification(),
                  staffNote);
          if (direct) {
            notifier.transferBooked(source.getId(), terms.amount(), booked, booked.id());
          }
          yield booked;
        }
        BankTransferRequest request =
            new BankTransferRequest(
                Objects.requireNonNull(terms.account()).getId(),
                Objects.requireNonNull(terms.holder()).getId(),
                Objects.requireNonNull(terms.target()).getId(),
                Objects.requireNonNull(terms.targetHolder()).getId(),
                terms.amount(),
                terms.note(),
                terms.justification(),
                staffNote,
                false);
        BankTransactionDto booked = ledger.bookLinkedTransfer(request, attempt.getFee());
        if (direct) {
          notifier.transferBooked(request.sourceAccountId(), request.amount(), booked, booked.id());
        }
        yield booked;
      }
      case HOLDER_TRANSFER -> {
        BankHolderTransferRequest request =
            new BankHolderTransferRequest(
                Objects.requireNonNull(terms.holder()).getId(),
                Objects.requireNonNull(terms.targetHolder()).getId(),
                terms.amount(),
                terms.note());
        BankTransactionDto booked =
            ledger.bookLinkedHolderTransfer(request, attempt.getFee(), staffNote);
        if (direct) {
          notifier.holderTransferBooked(request, booked, booked.id());
        }
        yield booked;
      }
      case AUTHORISATION -> throw new IllegalStateException("Authorisation has no posting");
    };
  }
}
