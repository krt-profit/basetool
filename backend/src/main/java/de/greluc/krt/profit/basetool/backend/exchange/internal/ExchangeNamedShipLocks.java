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

import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Locks the rows a change set names in one ascending pass before its ops are planned in the
 * client's order, so a batch and the member's bulk changes in the web queue instead of deadlocking
 * (REQ-HANGAR-010).
 */
@Component
@RequiredArgsConstructor
class ExchangeNamedShipLocks {

  private final ShipRepository shipRepository;

  /**
   * Locks the member's own ships among the named ones; a loaner and another member's ship stay
   * unlocked.
   *
   * @param member the acting member
   * @param rawIds the ids as sent; an absent one and one that is no Basetool id name no ship
   */
  void lockShips(@NotNull UUID member, @NotNull Stream<@Nullable String> rawIds) {
    lock(member, rawIds, false);
  }

  /**
   * Locks the member's loaners among the named rows; an own ship and another member's loaner stay
   * unlocked.
   *
   * @param member the acting member
   * @param rawIds the ids as sent; one that is no Basetool id names no loaner
   */
  void lockLoaners(@NotNull UUID member, @NotNull Stream<@Nullable String> rawIds) {
    lock(member, rawIds, true);
  }

  private void lock(
      @NotNull UUID member, @NotNull Stream<@Nullable String> rawIds, boolean loaners) {
    Set<UUID> named =
        rawIds
            .map(ExchangeIds::parse)
            .filter(Objects::nonNull)
            .collect(Collectors.toUnmodifiableSet());
    if (!named.isEmpty()) {
      shipRepository.lockNamedIds(member, named, loaners);
    }
  }
}
