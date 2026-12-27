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

package de.greluc.krt.profit.basetool.backend.exchange.web;

import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeCaller;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeTradeRouteCatalogService;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeTradeRouteSettingsService;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteCatalogDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteSettingsDto;
import de.greluc.krt.profit.basetool.backend.platform.api.SubjectAuthentication;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * What a trade-route request can name and the member's times, reachable only from the ingest
 * gateway (REQ-TXCH-007, REQ-TXCH-008).
 */
@RestController
@RequestMapping("/api/v1/exchange/trade-routes")
@RequiredArgsConstructor
@Tag(
    name = "Exchange — trade routes",
    description = "The catalogue and the times trade routes are computed with")
public class ExchangeTradeRouteController {

  private final ExchangeTradeRouteCatalogService catalogService;
  private final ExchangeTradeRouteSettingsService settingsService;

  /**
   * Returns what a request can name, the same for every member.
   *
   * @return the catalogue of the current data version
   */
  @NotNull
  @GetMapping("/catalog")
  @PreAuthorize("@exchangeGate.allows('exchange.traderoutes.plan', authentication)")
  @Operation(
      summary = "Exchange: the catalogue of the trade routes",
      description = "Gateway-only. What a trade-route request can name, without prices.")
  @ApiResponse(responseCode = "200", description = "The catalogue")
  public ResponseEntity<ExchangeTradeRouteCatalogDto> catalog() {
    return ResponseEntity.ok(catalogService.catalog());
  }

  /**
   * Returns the member's stop overheads and convoy surcharges.
   *
   * @param authentication the relayed acting member the gate admitted
   * @return the times by kind of place
   */
  @NotNull
  @GetMapping("/settings")
  @PreAuthorize("@exchangeGate.allows('exchange.traderoutes.plan', authentication)")
  @Operation(
      summary = "Exchange: the member's trade-route times",
      description = "Gateway-only. Stop overheads and convoy surcharges, defaults where unset.")
  @ApiResponse(responseCode = "200", description = "The times")
  public ResponseEntity<ExchangeTradeRouteSettingsDto> settings(
      @NotNull Authentication authentication) {
    return ResponseEntity.ok(
        settingsService.settings(ExchangeCaller.of((SubjectAuthentication) authentication)));
  }
}
