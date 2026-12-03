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
import de.greluc.krt.profit.basetool.backend.bank.api.BankConflictException;
import de.greluc.krt.profit.basetool.backend.bank.api.BankPurposeKind;
import de.greluc.krt.profit.basetool.backend.bank.api.BankRequestApprover;
import de.greluc.krt.profit.basetool.backend.kernel.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A confirm-before-post deposit, withdrawal or transfer request against a bank account
 * (REQ-BANK-022, REQ-BANK-041).
 *
 * <p>A mutable, off-ledger aggregate: it moves no money while {@code PENDING}. Only on confirmation
 * does it name the {@link #holder}, book a real {@link BankTransaction} and link it in {@link
 * #resultingTransaction}; any other status carries neither. {@link #account} and {@link #type} are
 * immutable; the requester may correct the remaining request fields while it is pending and not yet
 * owner-approved. Requester, decider and approver are loose {@code app_user} ids plus a name
 * snapshot, so the row survives user deletion.
 */
@Entity
@Table(name = "bank_booking_request")
@Getter
@Setter
@NoArgsConstructor
@ToString
public class BankBookingRequest extends AbstractEntity<UUID> {

  /** Surrogate primary key, generated client-side by Hibernate ({@code GenerationType.UUID}). */
  @Getter(onMethod_ = @__(@Override))
  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private UUID id;

  /**
   * The (source) account the request targets; immutable. An {@code ORG_UNIT}, {@code AREA} or
   * {@code CARTEL} account (REQ-BANK-039/-040).
   */
  @Nullable
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "account_id", updatable = false)
  @ToString.Exclude
  private BankAccount account;

  /**
   * The destination account for a {@code TRANSFER} request (REQ-BANK-040); {@code null} for {@code
   * DEPOSIT} / {@code WITHDRAWAL}. Immutable; any active account may be chosen.
   */
  @Nullable
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "target_account_id")
  @ToString.Exclude
  private BankAccount targetAccount;

  /** Whether the request is a deposit, a withdrawal or a transfer; immutable. */
  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16, updatable = false)
  private BankBookingRequestType type;

  @Nullable
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "linked_attempt_id", updatable = false)
  @ToString.Exclude
  private BankLinkedAttemptRecord linkedAttempt;

  @Nullable
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "requested_holder_id", updatable = false)
  @ToString.Exclude
  private BankHolder requestedHolder;

  @Nullable
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "requested_target_holder_id", updatable = false)
  @ToString.Exclude
  private BankHolder requestedTargetHolder;

  @Nullable
  @Column(name = "authorisation_id")
  private UUID authorisationId;

  /**
   * The requested whole-aUEC amount, strictly positive. Mutable while the request is {@code
   * PENDING} and unapproved (REQ-BANK-056) — an edit re-derives {@link #requiresOwnerApproval} from
   * it, so raising the amount past the requester's limit re-arms the approval gate rather than
   * slipping through on the original snapshot.
   */
  @Column(nullable = false, precision = 19, scale = 4)
  private BigDecimal amount;

  /**
   * Optional free-text note supplied by the requester; carried onto the booking on confirmation.
   */
  @Nullable
  @Column(length = 500)
  private String note;

  /**
   * Optional free-text justification (Begr&uuml;ndung) supplied by the requester, carried onto the
   * booking on confirmation (REQ-BANK-045). Captured only for a {@code WITHDRAWAL} / {@code
   * TRANSFER} and required when the source account type {@linkplain
   * BankAccountType#requiresDebitJustification() mandates a reason}; {@code null} otherwise.
   */
  @Nullable
  @Column(length = 500)
  private String justification;

  /**
   * The confirming bank employee's own note (REQ-BANK-054), written at confirmation and copied onto
   * {@link BankTransaction#getStaffNote()} of the resulting booking.
   *
   * <p>{@code null} while pending, on a rejected or cancelled request, and when none was recorded.
   */
  @Nullable
  @Column(length = 500)
  private String staffNote;

  /**
   * The payout recipient (Empf&auml;nger) named on a {@code WITHDRAWAL} request (REQ-BANK-055), as
   * opposed to the {@link #holder} who hands the money over.
   *
   * <p>At confirmation it overrides the requester-derived counterparty; {@code null} means the
   * requester and is always the case for deposits and transfers. Loose reference ({@code ON DELETE
   * SET NULL}); {@link #counterpartyHandle} keeps the row attributable.
   */
  @Nullable
  @Column(name = "counterparty_user_id")
  private UUID counterpartyUserId;

  /**
   * Deletion-proof handle snapshot of {@link #counterpartyUserId}, taken when the request is
   * raised. {@code null} exactly when {@link #counterpartyUserId} is {@code null}.
   */
  @Nullable
  @Column(name = "counterparty_handle", length = 255)
  private String counterpartyHandle;

  /**
   * The org unit of the named Empf&auml;nger, chosen at request time from <em>that user's</em>
   * direct memberships across all four kinds and validated server-side against them (a foreign unit
   * is a 400, mirroring the bank employee's path). {@code null} when no counterparty is named or
   * the requester left the unit blank.
   */
  @Nullable
  @Column(name = "counterparty_org_unit_id")
  private UUID counterpartyOrgUnitId;

  /**
   * Deletion-proof name snapshot of {@link #counterpartyOrgUnitId}, so the request list and the
   * booking it produces label the unit without a live polymorphic org-unit load. {@code null}
   * exactly when {@link #counterpartyOrgUnitId} is {@code null} (V232 CHECK).
   */
  @Nullable
  @Column(name = "counterparty_org_unit_name", length = 255)
  private String counterpartyOrgUnitName;

  /**
   * Snapshot at creation (REQ-BANK-043): whether this {@code DEPOSIT} request distributes {@link
   * #splitPercent} of the gross evenly across all active squadron accounts on confirmation (the
   * named account is credited the remainder). DEPOSIT-only and immutable; always {@code false} for
   * a withdrawal/transfer.
   */
  @Column(name = "split_enabled", nullable = false, updatable = false)
  private boolean splitEnabled = false;

  /**
   * The whole-percent (1–100) of the gross distributed across squadron accounts on confirmation
   * (REQ-BANK-043); {@code null} unless {@link #splitEnabled}. Snapshotted at creation — the
   * concrete per-account legs are resolved against the squadron-account set active at confirmation.
   * Immutable.
   */
  @Nullable
  @Column(name = "split_percent", precision = 5, scale = 2, updatable = false)
  private BigDecimal splitPercent;

  /** Lifecycle state; starts {@code PENDING} and reaches exactly one terminal state. */
  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private BankBookingRequestStatus status = BankBookingRequestStatus.PENDING;

  /**
   * The requesting officer/lead's {@code app_user} id (JWT {@code sub}); plain UUID with an {@code
   * ON DELETE SET NULL} FK so the request outlives the requester. Drives per-user isolation of the
   * "my requests" list and the cancel-own-request check (REQ-BANK-022).
   */
  @Nullable
  @Column(name = "requested_by", updatable = false)
  private UUID requestedBy;

  /** Denormalized effective-name snapshot of the requester; authoritative after user deletion. */
  @Column(name = "requester_handle", nullable = false, updatable = false)
  private String requesterHandle;

  /**
   * The holder recorded by the bank employee at confirmation (deposit → the player who received the
   * money; withdrawal → the player who paid it out); {@code null} until {@code CONFIRMED}.
   */
  @Nullable
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "holder_id")
  @ToString.Exclude
  private BankHolder holder;

  /** The ledger transaction booked on confirmation; {@code null} until {@code CONFIRMED}. */
  @Nullable
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "resulting_transaction_id")
  @ToString.Exclude
  private BankTransaction resultingTransaction;

  /**
   * The deciding bank employee's {@code app_user} id; {@code null} for pending/cancelled requests.
   */
  @Nullable
  @Column(name = "decided_by")
  private UUID decidedBy;

  /**
   * Denormalized effective-name snapshot of the deciding bank employee; {@code null} until decided.
   */
  @Nullable
  @Column(name = "decider_handle")
  private String deciderHandle;

  /**
   * When the request reached its terminal state (confirmed/rejected/cancelled); {@code null} while
   * pending.
   */
  @Nullable
  @Column(name = "decided_at")
  private Instant decidedAt;

  /** The bank employee's reason when the request was {@code REJECTED}; {@code null} otherwise. */
  @Nullable
  @Column(name = "reject_reason", length = 500)
  private String rejectReason;

  /**
   * Snapshot at creation (REQ-BANK-041): {@code true} iff the requested amount exceeded the
   * requester's applicable approval limit, so the bank employee's confirmation requires the
   * explicit "approval by the responsible holder obtained" checkbox. Immutable.
   */
  @Column(name = "requires_owner_approval", nullable = false)
  private boolean requiresOwnerApproval = false;

  /**
   * The requester's resolved approval limit at creation (REQ-BANK-041); {@code null} = unlimited
   * (no approval needed). Kept for display/audit. Immutable.
   */
  @Nullable
  @Column(name = "applicable_limit", precision = 19, scale = 4)
  private BigDecimal applicableLimit;

  /**
   * The class of approver that must approve this request before a bank employee may confirm it,
   * snapshotted at creation (REQ-BANK-046). {@code null} unless {@link #requiresOwnerApproval} is
   * set; immutable.
   */
  @Nullable
  @Enumerated(EnumType.STRING)
  @Column(name = "required_approver", length = 32)
  private BankRequestApprover requiredApprover;

  /**
   * {@code true} once the account's responsible holder granted approval in-app from the "Fremde
   * Anträge" tab (REQ-BANK-041); pre-fills the bank employee's confirmation checkbox. Meaningful
   * only when {@link #requiresOwnerApproval} is set.
   */
  @Column(name = "owner_approval_granted", nullable = false)
  private boolean ownerApprovalGranted = false;

  /**
   * The responsible holder's {@code app_user} id who granted in-app approval; {@code null} until
   * granted. Loose reference ({@code ON DELETE SET NULL}).
   */
  @Nullable
  @Column(name = "owner_approval_granted_by")
  private UUID ownerApprovalGrantedBy;

  /**
   * Denormalized effective-name snapshot of the responsible holder who granted approval; {@code
   * null} until granted.
   */
  @Nullable
  @Column(name = "owner_approval_granted_by_handle")
  private String ownerApprovalGrantedByHandle;

  /** When the responsible holder granted in-app approval; {@code null} until granted. */
  @Nullable
  @Column(name = "owner_approval_granted_at")
  private Instant ownerApprovalGrantedAt;

  /**
   * What the request is for when another module raised it through the bank's command API
   * (REQ-BANK-061); {@code null} for every request a member or employee filed. Immutable; set
   * together with {@link #purposeRef}.
   */
  @Nullable
  @Enumerated(EnumType.STRING)
  @Column(name = "purpose_kind", length = 32, updatable = false)
  private BankPurposeKind purposeKind;

  /**
   * The owner's opaque id for the thing the request pays for; the bank never reads it, it only
   * hands it back to the observer of {@link #purposeKind}. Immutable.
   */
  @Nullable
  @Column(name = "purpose_ref", updatable = false)
  private UUID purposeRef;

  /**
   * The connected application that raised the request through the exchange, as the registry client
   * id the exchange gate admitted (REQ-BANK-067); {@code null} for a request raised in the
   * Basetool. Immutable.
   */
  @Nullable
  @Column(name = "client_id", length = 63, updatable = false)
  private String clientId;

  /**
   * The client's {@code Idempotency-Key} of the raise (REQ-BXCH-004), unique per client and
   * requester, so a retry after a lost answer finds this request; {@code null} for a request raised
   * without one. Immutable.
   */
  @Nullable
  @Column(name = "idempotency_key", length = 128, updatable = false)
  private String idempotencyKey;

  /**
   * The patch change whose currency wipe cancelled the request as its reason (REQ-PATCH-042);
   * {@code null} for every other request.
   */
  @Nullable
  @Setter(AccessLevel.NONE)
  @Column(name = "cancelled_by_patch_change")
  private UUID cancelledByPatchChange;

  /**
   * Rejects a decision on a request that is no longer pending (already
   * confirmed/rejected/cancelled), which blocks double decisions (REQ-BANK-023).
   *
   * @throws BankConflictException with {@code BANK_REQUEST_NOT_PENDING} when not pending
   */
  void requirePending() {
    if (status != BankBookingRequestStatus.PENDING) {
      throw new BankConflictException(
          BankConflictException.CODE_BANK_REQUEST_NOT_PENDING,
          "The booking request is no longer pending",
          Map.of("status", status.name()));
    }
  }

  /**
   * Cancels the pending request for a patch change's currency wipe, which keeps the patch change as
   * the reason (REQ-PATCH-042, REQ-PATCH-043).
   *
   * @param patchChangeId the patch change
   * @param at the cancellation time
   * @throws BankConflictException with {@code BANK_REQUEST_NOT_PENDING} when not pending
   */
  void cancelByPatchChange(@NotNull UUID patchChangeId, @NotNull Instant at) {
    requirePending();
    status = BankBookingRequestStatus.CANCELLED;
    decidedAt = at;
    cancelledByPatchChange = patchChangeId;
  }

  /**
   * Stamps a resolved counterparty snapshot onto the request, clearing all four counterparty
   * columns when it is {@code null}.
   *
   * @param counterparty the resolved snapshot, or {@code null} to clear
   */
  void applyCounterparty(@Nullable CounterpartySnapshot counterparty) {
    setCounterpartyUserId(counterparty == null ? null : counterparty.userId());
    setCounterpartyHandle(counterparty == null ? null : counterparty.handle());
    setCounterpartyOrgUnitId(counterparty == null ? null : counterparty.orgUnitId());
    setCounterpartyOrgUnitName(counterparty == null ? null : counterparty.orgUnitName());
  }

  /**
   * Tells whether the request already names this counterparty in this org unit; a correction that
   * names it again keeps the stored snapshot, even after the counterparty left that unit
   * (REQ-BANK-056, REQ-BXCH-004).
   *
   * @param userId the counterparty a correction names, or {@code null}
   * @param orgUnitId that counterparty's org unit, or {@code null}
   * @return {@code true} when both equal the stored ones
   */
  boolean namesCounterparty(@Nullable UUID userId, @Nullable UUID orgUnitId) {
    return Objects.equals(getCounterpartyUserId(), userId)
        && Objects.equals(getCounterpartyOrgUnitId(), orgUnitId);
  }

  /**
   * Reads the frozen linked game fee.
   *
   * @return the fee in whole aUEC, or {@code null} for an ordinary request
   */
  @Nullable
  public BigDecimal getLinkedFee() {
    return linkedAttempt == null ? null : linkedAttempt.getFee();
  }

  /**
   * Tells whether the confirming employee selects the custodian of this request.
   *
   * @return {@code true} for a linked deposit or withdrawal submitted without a custodian
   */
  boolean confirmerSelectsCustodian() {
    return linkedAttempt != null
        && requestedHolder == null
        && (type == BankBookingRequestType.DEPOSIT || type == BankBookingRequestType.WITHDRAWAL);
  }

  /**
   * Shortens the request id for audit details.
   *
   * @return the first id segment
   */
  String shortId() {
    String text = id.toString();
    return text.substring(0, text.indexOf('-'));
  }

  /**
   * Reads the source account id, if this request concerns an account.
   *
   * @return the account id, or {@code null} for a custody-only request
   */
  @Nullable
  public UUID accountId() {
    return account == null ? null : account.getId();
  }

  /**
   * Reads the source account number, if this request concerns an account.
   *
   * @return the account number, or {@code null} for a custody-only request
   */
  @Nullable
  public String accountNo() {
    return account == null ? null : account.getAccountNo();
  }
}
