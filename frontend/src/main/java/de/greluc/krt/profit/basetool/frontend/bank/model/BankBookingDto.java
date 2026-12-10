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

package de.greluc.krt.profit.basetool.frontend.bank.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.BackendEnumAsString;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Frontend mirror of one booking-history row (K1 page): this account's ledger leg with its
 * transaction context and, for transfers, the counter side.
 *
 * @param postingId the leg's id
 * @param transactionId the owning transaction's id (the reversal target)
 * @param type transaction type enum name ({@code DEPOSIT}, {@code WITHDRAWAL}, {@code TRANSFER},
 *     {@code WIPE_RESET}, {@code REVERSAL})
 * @param amount the signed amount of this account's leg
 * @param holderHandle the holder whose stash this leg changed
 * @param note the transaction's free-text note, may be {@code null}
 * @param justification the justification (Begr&uuml;ndung) of a {@code WITHDRAWAL} / {@code
 *     TRANSFER} (REQ-BANK-045), may be {@code null}
 * @param staffNote the booking bank employee's note (REQ-BANK-054); always {@code null} on an
 *     org-unit member-facing row (REQ-BANK-038)
 * @param createdAt the booking instant (UTC)
 * @param reversedTransactionId for reversal rows the corrected transaction's id, else {@code null}
 * @param reversedByTransactionId the id of the reversal that corrects this row's transaction, or
 *     {@code null} while it stands; a non-null value marks the row as reversed and withholds the
 *     reverse action
 * @param counterAccountNo for transfer legs the other account's number, {@code null} otherwise
 * @param counterAccountName for transfer legs the other account's name
 * @param counterHolderHandle for transfer legs the holder on the other leg
 * @param intraAccount {@code true} for intra-account holder rebookings (custody moved, the balance
 *     did not)
 * @param transferFee the in-game transfer fee borne by the debited source (REQ-BANK-033); {@code 0}
 *     for non-fee rows; an outgoing leg is the gross debited
 * @param counterpartyHandle for a {@code DEPOSIT}/{@code WITHDRAWAL} the recorded counterparty's
 *     handle (REQ-BANK-044), {@code null} otherwise
 * @param counterpartyOrgUnitName the counterparty's org-unit name, or {@code null} when none was
 *     recorded
 */
@DtoMirror
public record BankBookingDto(
    UUID postingId,
    UUID transactionId,
    @BackendEnumAsString String type,
    BigDecimal amount,
    String holderHandle,
    @Nullable String note,
    @Nullable String justification,
    @Nullable String staffNote,
    Instant createdAt,
    @Nullable UUID reversedTransactionId,
    @Nullable UUID reversedByTransactionId,
    @Nullable String counterAccountNo,
    @Nullable String counterAccountName,
    @Nullable String counterHolderHandle,
    boolean intraAccount,
    BigDecimal transferFee,
    @Nullable String counterpartyHandle,
    @Nullable String counterpartyOrgUnitName) {}
