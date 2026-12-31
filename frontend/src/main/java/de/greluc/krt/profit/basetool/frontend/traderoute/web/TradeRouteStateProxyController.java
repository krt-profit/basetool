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

import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** The switch for a map that stays open while the route tool is off (REQ-TRADE-168). */
@RestController
@AnswersWhileSwitchedOff
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('KRT_MEMBER', 'ADMIN')")
public class TradeRouteStateProxyController {

  private final TradeRouteFeatureState featureState;

  /**
   * Reads the same switch the route pages check.
   *
   * @return whether the tool is on
   */
  @GetMapping("/api/proxy/trade-routes/state")
  public ResponseEntity<Boolean> state() {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(featureState.isOn());
  }
}
