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

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Finds the accounts whose stop at zero an earlier wipe already counted for the debits a later wipe
 * sees again (REQ-PATCH-041).
 *
 * <p>An earlier reset takes effect at its live time but books at its trigger. A later live time
 * between the two sees the money that reset could not take off, because it was spent after its live
 * time, as still held; since the account ended at zero, that later wipe stops at zero again for the
 * same debits. An earlier reset stopped an account at zero when its leg there took off less than
 * the account's positive balance before that reset's live time.
 */
@Component
@RequiredArgsConstructor
class BankWipeEarlierClamps {

  private final BankTransactionRepository transactions;
  private final BankPostingRepository postings;

  /**
   * Lists the accounts an earlier reset spanning the live time stopped at zero.
   *
   * @param liveAt the later wipe's live time
   * @return the account ids, empty when no earlier reset spans it
   */
  @NotNull
  @Unmodifiable
  Set<UUID> accounts(@NotNull Instant liveAt) {
    Set<UUID> clamped = new HashSet<>();
    for (BankTransaction reset : transactions.findWipeResetsSpanning(liveAt)) {
      Instant effectiveAt = Objects.requireNonNull(reset.getEffectiveAt());
      clamped.addAll(
          stoppedAtZero(
              BankAccountBalance.byAccount(postings.accountBalancesBefore(effectiveAt)),
              BankAccountBalance.byAccount(postings.accountAmountsIn(reset.getId()))));
    }
    return Set.copyOf(clamped);
  }

  /**
   * Picks the accounts a reset's legs left with part of their positive balance; the legs are
   * negative, so the reset stopped an account at zero where balance and leg still sum above zero.
   *
   * @param atLiveTime the balances before the reset's live time by account
   * @param legs the reset's legs by account; an account without one counts as zero
   * @return the accounts the reset stopped at zero
   */
  static @NotNull Set<UUID> stoppedAtZero(
      @NotNull Map<UUID, BigDecimal> atLiveTime, @NotNull Map<UUID, BigDecimal> legs) {
    return atLiveTime.entrySet().stream()
        .filter(balance -> balance.getValue().signum() > 0)
        .filter(balance ->
            balance.getValue().add(legs.getOrDefault(balance.getKey(), BigDecimal.ZERO)).signum()
                > 0)
        .map(Map.Entry::getKey)
        .collect(Collectors.toSet());
  }
}
