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

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import de.greluc.krt.profit.basetool.frontend.traderoute.client.TradeRouteBackendClient;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.TradeRouteStateResponse;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Whether the route tool is switched on (REQ-TRADE-168), read from the backend and remembered for a
 * short while, because the sidebar asks on every page. A failed read is not remembered.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class TradeRouteFeatureState {

  /** How long a successful answer is kept. */
  static final Duration TTL = Duration.ofSeconds(30);

  /** The status that stands for an answer without a body. */
  private static final int BAD_GATEWAY = 502;

  private final TradeRouteBackendClient tradeRoutes;

  private volatile Remembered remembered;

  /**
   * Tells whether other pages offer the route tool. A failed read hides it.
   *
   * @return {@code true} while the backend says the tool is on
   */
  public boolean enabled() {
    try {
      return isOn();
    } catch (BackendServiceException e) {
      SectionFallback.rethrowIfReauthenticationRequired(e);
      log.debug("Trade route state unavailable: {}", e.getMessage());
      return false;
    }
  }

  /**
   * Tells whether the pages of the route tool open.
   *
   * @return {@code true} while the backend says the tool is on
   * @throws BackendServiceException when nobody knows, which is an outage and no switched-off tool
   */
  boolean isOn() {
    return current().enabled();
  }

  /**
   * Tells how many saved routes a member may have.
   *
   * @return the limit
   * @throws BackendServiceException when the state cannot be read
   */
  public int savedRouteLimit() {
    return current().savedRouteLimit();
  }

  /**
   * Tells how many ended flights a member keeps.
   *
   * @return the limit
   * @throws BackendServiceException when the state cannot be read
   */
  public int flightHistoryLimit() {
    return current().flightHistoryLimit();
  }

  private @NotNull TradeRouteStateResponse current() {
    Remembered last = remembered;
    if (last != null && last.until().isAfter(Instant.now())) {
      return last.state();
    }
    TradeRouteStateResponse state = tradeRoutes.state();
    if (state == null) {
      throw new BackendServiceException(
          "The trade route state came without a body", null, BAD_GATEWAY);
    }
    remembered = new Remembered(state, Instant.now().plus(TTL));
    return state;
  }

  /** Forgets the remembered answer, as an admin has just changed the switch. */
  public void evict() {
    remembered = null;
  }

  private record Remembered(TradeRouteStateResponse state, Instant until) {}
}
