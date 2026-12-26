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

import de.greluc.krt.profit.basetool.frontend.traderoute.client.TradeRouteBackendClient;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.TradeRouteSettingsResponse;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.TradeRouteSettingsUpdateRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * AJAX proxy of the trade-route pages ({@code /api/proxy/trade-routes/**}); the backend decides all
 * authorization.
 */
@RestController
@RequestMapping("/api/proxy/trade-routes")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class TradeRouteProxyController {

  private final TradeRouteBackendClient tradeRoutes;
  private final TradeRouteFeatureState featureState;

  /**
   * Reads the switch of the route tool.
   *
   * @return the stored switch and its version
   */
  @GetMapping("/admin/settings")
  @PreAuthorize("hasRole('ADMIN')")
  public ResponseEntity<TradeRouteSettingsResponse> settings() {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(tradeRoutes.settings());
  }

  /**
   * Forwards the switch of the route tool.
   *
   * @param request the switch and the version the page last saw
   * @return the stored switch and its new version
   */
  @PutMapping("/admin/settings")
  @PreAuthorize("hasRole('ADMIN')")
  public TradeRouteSettingsResponse updateSettings(
      @RequestBody @Valid @NotNull TradeRouteSettingsUpdateRequest request) {
    TradeRouteSettingsResponse stored = tradeRoutes.updateSettings(request);
    featureState.evict();
    return stored;
  }
}
