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
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeTradeRouteOpeningService;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteJobDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteOpenDto.ExchangeTradeRouteOpenSavedDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteOpenDto.ExchangeTradeRouteOpenSharedDto;
import de.greluc.krt.profit.basetool.backend.platform.api.SubjectAuthentication;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Opens saved and shared trade routes for an exchange client (REQ-TXCH-014). */
@RestController
@RequestMapping("/api/v1/exchange/trade-routes/jobs")
@RequiredArgsConstructor
@Tag(name = "Exchange — trade routes", description = "Trade routes for the member's clients")
public class ExchangeTradeRouteOpeningController {

  private final ExchangeTradeRouteOpeningService openings;

  /**
   * Opens a saved route of the member.
   *
   * @param body the route and, if the client brings some, the ships
   * @param authentication the acting member and client
   * @return the job
   */
  @NotNull
  @PostMapping("/open-saved")
  @PreAuthorize("@exchangeGate.allows('exchange.traderoutes.plan', authentication)")
  @Operation(
      summary = "Exchange: open one of my saved trade routes",
      description =
          "Gateway-only. Plans the cargo anew on today's data and names the deviations. Also needs"
              + " the capability to read the saved routes.")
  @ApiResponse(responseCode = "202", description = "The job, waiting, running or answered")
  @ApiResponse(responseCode = "400", description = "The ships cannot be used")
  @ApiResponse(responseCode = "403", description = "A route, ship or loadout it may not read")
  @ApiResponse(responseCode = "404", description = "Unknown or foreign route")
  @ApiResponse(responseCode = "429", description = "The member started too many jobs")
  @ApiResponse(responseCode = "503", description = "No job can be taken on right now")
  public ResponseEntity<ExchangeTradeRouteJobDto> openSaved(
      @NotNull @Valid @RequestBody ExchangeTradeRouteOpenSavedDto body,
      @NotNull Authentication authentication) {
    return ResponseEntity.accepted()
        .body(
            openings.openSaved(
                body, ExchangeCaller.of((SubjectAuthentication) authentication), authentication));
  }

  /**
   * Opens a shared route by its code.
   *
   * @param body the code and, if the client brings some, the ships
   * @param authentication the acting member and client
   * @return the job
   */
  @NotNull
  @PostMapping("/open-shared")
  @PreAuthorize("@exchangeGate.allows('exchange.traderoutes.plan', authentication)")
  @Operation(
      summary = "Exchange: open a shared trade route by its code",
      description =
          "Gateway-only. Plans the cargo anew on today's data and names the deviations; nothing is"
              + " stored. Every call costs one of the member's code lookups, web included.")
  @ApiResponse(responseCode = "202", description = "The job, waiting, running or answered")
  @ApiResponse(responseCode = "400", description = "The ships cannot be used")
  @ApiResponse(responseCode = "403", description = "A hangar ship or loadout it may not read")
  @ApiResponse(responseCode = "404", description = "The code opens no trade route")
  @ApiResponse(responseCode = "429", description = "Too many jobs or code lookups")
  @ApiResponse(responseCode = "503", description = "No job can be taken on right now")
  public ResponseEntity<ExchangeTradeRouteJobDto> openShared(
      @NotNull @Valid @RequestBody ExchangeTradeRouteOpenSharedDto body,
      @NotNull Authentication authentication) {
    return ResponseEntity.accepted()
        .body(
            openings.openShared(
                body, ExchangeCaller.of((SubjectAuthentication) authentication), authentication));
  }
}
