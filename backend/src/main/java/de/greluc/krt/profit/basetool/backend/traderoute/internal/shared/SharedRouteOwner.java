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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.shared;

import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKindOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteSwitch;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Tells the module of the share codes which routes open (ADR-0494). */
@Component
@RequiredArgsConstructor
class SharedRouteOwner implements ShareKindOwner {

  private final SharedRouteRepository routes;
  private final SharedRouteService service;
  private final TradeRouteSwitch tool;

  @Override
  public @NotNull ShareKind kind() {
    return ShareKind.ROUTE;
  }

  /**
   * Tells whether a shared route opens. Every member may open it while the route tool is on.
   *
   * @param targetId the shared route
   * @param memberId the member, for whom nothing differs
   * @return {@code true} when it is still shared and the tool is on
   */
  @Override
  public boolean opensFor(@NotNull UUID targetId, @NotNull UUID memberId) {
    return tool.isEnabled() && routes.existsById(targetId);
  }

  @Override
  public int endSharesOf(@NotNull UUID ownerId) {
    return service.endAll(ownerId);
  }
}
