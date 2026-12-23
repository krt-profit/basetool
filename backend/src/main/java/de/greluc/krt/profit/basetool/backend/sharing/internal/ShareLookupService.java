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

package de.greluc.krt.profit.basetool.backend.sharing.internal;

import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.RateLimitExceededException;
import de.greluc.krt.profit.basetool.backend.platform.api.KeyedTokenBudget;
import de.greluc.krt.profit.basetool.backend.sharing.api.OpenedShare;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCode;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKindOwner;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareLookup;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Resolves share codes (REQ-TRADE-090). Each member has one budget for every kind of share and
 * every channel, held in this instance. A log line about a lookup never names the code
 * (REQ-TRADE-089).
 */
@Service
class ShareLookupService implements ShareLookup {

  /** The one answer for a text that is no code, an unknown, an ended and a closed one. */
  static final String NOT_FOUND = "Share not found";

  private static final String RATE_LIMITED = "problem.rate_limit_exceeded.detail";

  private final ShareRepository shares;
  private final ShareLookupMetrics metrics;
  private final Map<ShareKind, ShareKindOwner> owners;
  private final KeyedTokenBudget<UUID> budget;

  /**
   * Creates the lookup with a full budget for every member.
   *
   * @param shares the running shares
   * @param metrics counts the outcomes
   * @param owners the modules that own the shared things, at most one per kind
   * @param properties the size of the budget
   */
  ShareLookupService(
      @NotNull ShareRepository shares,
      @NotNull ShareLookupMetrics metrics,
      @NotNull List<ShareKindOwner> owners,
      @NotNull SharingProperties properties) {
    this.shares = shares;
    this.metrics = metrics;
    this.owners =
        owners.stream()
            .collect(Collectors.toUnmodifiableMap(ShareKindOwner::kind, Function.identity()));
    this.budget =
        KeyedTokenBudget.refilledPerPeriod(
            properties.lookupBudget().capacity(), properties.lookupBudget().period());
  }

  @Override
  @Transactional(readOnly = true)
  public @NotNull OpenedShare open(@Nullable String input, @NotNull UUID memberId) {
    long retryAfterSeconds = budget.spend(memberId);
    if (retryAfterSeconds > 0) {
      metrics.count(ShareLookupOutcome.LIMITED);
      throw new RateLimitExceededException(RATE_LIMITED, retryAfterSeconds);
    }
    OpenedShare share =
        ShareCode.parse(input)
            .flatMap(code -> shares.findByCode(code.value()))
            .map(Share::opened)
            .filter(found -> opens(found, memberId))
            .orElse(null);
    if (share == null) {
      metrics.count(ShareLookupOutcome.UNKNOWN);
      throw new NotFoundException(NOT_FOUND);
    }
    metrics.count(ShareLookupOutcome.of(share.target().kind()));
    return share;
  }

  /**
   * Asks the module of a share's kind whether the target opens for the member.
   *
   * @param share the running share
   * @param memberId the member
   * @return {@code true} when it opens
   */
  private boolean opens(@NotNull OpenedShare share, @NotNull UUID memberId) {
    ShareKindOwner owner = owners.get(share.target().kind());
    return owner != null && owner.opensFor(share.target().id(), memberId);
  }
}
