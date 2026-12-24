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

package de.greluc.krt.profit.basetool.frontend.traderoute.web;

import de.greluc.krt.profit.basetool.frontend.kernel.web.RememberedSwitch;
import de.greluc.krt.profit.basetool.frontend.traderoute.client.TradeRouteBackendClient;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.TradeRouteStateResponse;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Whether the route tool is switched on (REQ-TRADE-167), on, off or unknown. */
@Component
public class TradeRouteFeatureState {

  private final RememberedSwitch tool;

  /**
   * Creates the state over the backend's switch.
   *
   * @param tradeRoutes reads the switch
   */
  public TradeRouteFeatureState(@NotNull TradeRouteBackendClient tradeRoutes) {
    tool =
        new RememberedSwitch(
            "trade-routes",
            () -> {
              TradeRouteStateResponse state = tradeRoutes.state();
              return state == null ? null : state.enabled();
            });
  }

  /**
   * Tells whether the entries of the route tool are shown.
   *
   * @return {@code true} while the backend says the tool is on
   */
  public boolean enabled() {
    return tool.isOn();
  }

  /**
   * Tells whether the pages of the route tool are closed.
   *
   * @return {@code true} while the backend says the tool is off, {@code false} when it is on or
   *     could not be asked
   */
  public boolean switchedOff() {
    return tool.isOff();
  }

  /** Forgets the remembered answer, as an admin has just changed the switch. */
  public void evict() {
    tool.evict();
  }
}
