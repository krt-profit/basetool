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

import de.greluc.krt.profit.basetool.frontend.kernel.web.RememberedAnswer;
import de.greluc.krt.profit.basetool.frontend.traderoute.client.TradeRouteBackendClient;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.TradeRouteStateResponse;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The state of the route tool: its switch (REQ-TRADE-167), on, off or unknown, and how many saved
 * routes a member may have.
 */
@Component
public class TradeRouteFeatureState {

  private final RememberedAnswer<TradeRouteStateResponse> tool;

  /**
   * Creates the state over the backend's answer.
   *
   * @param tradeRoutes reads the state
   */
  public TradeRouteFeatureState(@NotNull TradeRouteBackendClient tradeRoutes) {
    tool = new RememberedAnswer<>("trade-routes", tradeRoutes::state);
  }

  /**
   * Tells whether the entries of the route tool are shown.
   *
   * @return {@code true} while the backend says the tool is on
   */
  public boolean enabled() {
    TradeRouteStateResponse state = tool.current();
    return state != null && state.enabled();
  }

  /**
   * Tells whether the pages of the route tool are closed.
   *
   * @return {@code true} while the backend says the tool is off, {@code false} when it is on or
   *     could not be asked
   */
  public boolean switchedOff() {
    TradeRouteStateResponse state = tool.current();
    return state != null && !state.enabled();
  }

  /**
   * Tells how many saved routes a member may have.
   *
   * @return the limit, or {@code null} when the backend could not be asked
   */
  public @Nullable Integer savedRouteLimit() {
    TradeRouteStateResponse state = tool.current();
    return state == null ? null : state.savedRouteLimit();
  }

  /** Forgets the remembered answer, as an admin has just changed the switch. */
  public void evict() {
    tool.evict();
  }
}
