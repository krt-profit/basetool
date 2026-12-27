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

import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteTool;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The conditions a trade-route request meets beside the exchange's own (REQ-TXCH-001): the route
 * tool is switched on, and the acting member holds the tool's gate, {@code KRT_MEMBER} or {@code
 * ADMIN} among their stored roles.
 */
@Component
@RequiredArgsConstructor
public class TradeRouteExchangeAccess {

  private static final Set<String> TOOL_ROLES = Set.of(Roles.KRT_MEMBER, Roles.ADMIN);

  private final TradeRouteTool tool;
  private final UserRepository users;

  /**
   * Finds the first condition a request does not meet.
   *
   * @param path the raw request URI, or {@code null} outside a servlet request
   * @param memberId the acting member
   * @return the condition, or empty for an allowed request and for one outside the family
   */
  @NotNull
  Optional<Denial> denialOf(@Nullable String path, @NotNull UUID memberId) {
    if (!TradeRouteExchangeRoutes.isTradeRoute(path)) {
      return Optional.empty();
    }
    if (!tool.isEnabled()) {
      return Optional.of(Denial.TOOL_SWITCHED_OFF);
    }
    return users.hasAnyRoleCode(memberId, TOOL_ROLES)
        ? Optional.empty()
        : Optional.of(Denial.NOT_A_MEMBER);
  }

  /** Why a trade-route request is refused. */
  enum Denial {
    /** The route tool is switched off. */
    TOOL_SWITCHED_OFF,
    /** The acting member holds neither role the tool asks for. */
    NOT_A_MEMBER
  }
}
