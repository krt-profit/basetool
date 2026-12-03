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

import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Finds or opens the order's position on the Bank account that a deposit credits. */
@Component
@RequiredArgsConstructor
class JobOrderMoneyDepositPositions {
  private final JobOrderMoneyAccountHoldingRepository holdings;

  /**
   * Reads the order's position on a Bank account and checks the revision the caller observed; an
   * account without a position has revision zero.
   *
   * @param orderId the order
   * @param bankAccountId the Bank account the deposit credits
   * @param observedRevision the position revision the caller observed
   * @return the existing position, if any, and its revision
   */
  Basis observe(UUID orderId, UUID bankAccountId, @Nullable Long observedRevision) {
    var position = holdings.findByOrderIdAndBankAccountId(orderId, bankAccountId);
    long revision = position.map(JobOrderMoneyAccountHolding::getRevision).orElse(0L);
    OptimisticLock.check(
        revision,
        observedRevision,
        JobOrderMoneyAccountHolding.class,
        position.map(JobOrderMoneyAccountHolding::getId).orElse(null));
    return new Basis(orderId, bankAccountId, position, revision);
  }

  /**
   * Returns the identifier of the observed position, opening it first when the order has none on
   * that account.
   *
   * @param basis the observed basis
   * @return the position's identifier
   */
  UUID openId(Basis basis) {
    return Objects.requireNonNull(
        basis.position().orElseGet(() -> create(basis.orderId(), basis.bankAccountId())).getId());
  }

  /**
   * Returns the identifier of the order's position on a Bank account, opening it first when the
   * order has none; for a replacement whose caller observed no position revision.
   *
   * @param orderId the order
   * @param bankAccountId the Bank account the deposit credits
   * @return the position's identifier
   */
  UUID openId(UUID orderId, UUID bankAccountId) {
    return Objects.requireNonNull(
        holdings
            .findByOrderIdAndBankAccountId(orderId, bankAccountId)
            .orElseGet(() -> create(orderId, bankAccountId))
            .getId());
  }

  private JobOrderMoneyAccountHolding create(UUID orderId, UUID bankAccountId) {
    return holdings.saveAndFlush(new JobOrderMoneyAccountHolding(orderId, bankAccountId));
  }

  /**
   * The order's observed position on one Bank account.
   *
   * @param orderId the order
   * @param bankAccountId the Bank account
   * @param position the existing position, or empty when the order has none on the account
   * @param revision the position's revision, zero without a position
   */
  record Basis(
      UUID orderId,
      UUID bankAccountId,
      Optional<JobOrderMoneyAccountHolding> position,
      long revision) {}
}
