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
 * short while, because the sidebar asks on every page. A failed read answers {@code false} and is
 * not remembered.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class TradeRouteFeatureState {

  /** How long a successful answer is kept. */
  static final Duration TTL = Duration.ofSeconds(30);

  /** What a failed read answers. */
  private static final TradeRouteStateResponse UNKNOWN = new TradeRouteStateResponse(false, 0);

  private final TradeRouteBackendClient tradeRoutes;

  private volatile Remembered remembered;

  /**
   * Tells whether the pages of the route tool are shown.
   *
   * @return {@code true} while the backend says the tool is on
   */
  public boolean enabled() {
    return current().enabled();
  }

  /**
   * Tells how many saved routes a member may have.
   *
   * @return the limit, 0 while the state cannot be read
   */
  public int savedRouteLimit() {
    return current().savedRouteLimit();
  }

  private @NotNull TradeRouteStateResponse current() {
    Remembered last = remembered;
    if (last != null && last.until().isAfter(Instant.now())) {
      return last.state();
    }
    try {
      TradeRouteStateResponse state = tradeRoutes.state();
      if (state == null) {
        return UNKNOWN;
      }
      remembered = new Remembered(state, Instant.now().plus(TTL));
      return state;
    } catch (BackendServiceException e) {
      SectionFallback.rethrowIfReauthenticationRequired(e);
      log.debug("Trade route state unavailable: {}", e.getMessage());
      return UNKNOWN;
    }
  }

  /** Forgets the remembered answer, as an admin has just changed the switch. */
  public void evict() {
    remembered = null;
  }

  private record Remembered(TradeRouteStateResponse state, Instant until) {}
}
