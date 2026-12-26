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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Locks every route some accounts hold before an account row is locked. A writer of a route locks
 * the route first and references the account afterwards (REQ-SEC-046, REQ-TRADE-170).
 */
@Component
class MemberRouteLocks {

  private final List<MemberRoutes> kinds;

  /**
   * Fixes the order of the kinds: saved, shared and unit routes, by their summary keys.
   *
   * @param kinds the kinds of routes an account holds
   */
  MemberRouteLocks(@NotNull List<MemberRoutes> kinds) {
    this.kinds = kinds.stream().sorted(Comparator.comparing(MemberRoutes::summaryKey)).toList();
  }

  /**
   * Locks the routes of some accounts until the transaction ends.
   *
   * @param memberIds the accounts
   */
  void lock(@NotNull Collection<UUID> memberIds) {
    kinds.forEach(kind -> kind.lockOf(memberIds));
  }
}
