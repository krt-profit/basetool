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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Keeps the {@code Idempotency-Key} of a take-over with the copy it created, so a repeat after a
 * lost answer finds the copy (REQ-LXCH-009). The caller holds the member's loaner lock, which lets
 * two take-overs of a member decide one after the other.
 */
@Component
@RequiredArgsConstructor
public class ExchangeLoadoutTakeOverKeys {

  private final ExchangeLoadoutTakeOverRepository takeOvers;
  private final Clock clock;

  /**
   * Finds the copy the client already created for the member under a key.
   *
   * @param caller the client and member
   * @param idempotencyKey the client's key
   * @return the copy's id, or empty when there was none or it is deleted
   */
  public @NotNull Optional<UUID> copyUnder(
      @NotNull ExchangeCaller caller, @NotNull String idempotencyKey) {
    return takeOvers
        .findByUserIdAndClientIdAndIdempotencyKey(
            caller.member(), caller.clientId(), idempotencyKey)
        .map(ExchangeLoadoutTakeOver::getLoadoutId);
  }

  /**
   * Keeps the key with a new copy.
   *
   * @param caller the client and member
   * @param idempotencyKey the client's key
   * @param loadoutId the copy
   */
  public void keep(
      @NotNull ExchangeCaller caller, @NotNull String idempotencyKey, @NotNull UUID loadoutId) {
    takeOvers.save(
        ExchangeLoadoutTakeOver.builder()
            .loadoutId(loadoutId)
            .userId(caller.member())
            .clientId(caller.clientId())
            .idempotencyKey(idempotencyKey)
            .createdAt(clock.instant())
            .build());
  }
}
