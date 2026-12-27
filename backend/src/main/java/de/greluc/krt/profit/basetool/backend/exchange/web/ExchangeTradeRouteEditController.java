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
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeTradeRouteEditService;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteJobDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteStepDto.ExchangeTradeRouteAlternativesDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteStepDto.ExchangeTradeRouteCandidatesDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteStepDto.ExchangeTradeRouteOptimiseDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteStepDto.ExchangeTradeRouteReplanDto;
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

/** Edits computed trade routes for an exchange client (REQ-TXCH-015, REQ-TXCH-016). */
@RestController
@RequestMapping("/api/v1/exchange/trade-routes/jobs")
@RequiredArgsConstructor
@Tag(name = "Exchange — trade routes", description = "Trade routes for the member's clients")
public class ExchangeTradeRouteEditController {

  private final ExchangeTradeRouteEditService edits;

  /**
   * Plans the cargo of given stops.
   *
   * @param body the step
   * @param authentication the acting member and client
   * @return the job
   */
  @NotNull
  @PostMapping("/replan")
  @PreAuthorize("@exchangeGate.allows('exchange.traderoutes.plan', authentication)")
  @Operation(
      summary = "Exchange: plan the cargo of given stops",
      description =
          "Gateway-only. Anew, on the kept plan, with held earlier cargo or with taken"
              + " alternatives.")
  @ApiResponse(responseCode = "202", description = "The job, waiting, running or answered")
  @ApiResponse(responseCode = "400", description = "The step does not fit its route")
  @ApiResponse(responseCode = "403", description = "A hangar ship or loadout it may not read")
  @ApiResponse(responseCode = "404", description = "The base expired")
  @ApiResponse(responseCode = "409", description = "The base is no route a step can use")
  @ApiResponse(responseCode = "429", description = "The member started too many jobs")
  @ApiResponse(responseCode = "503", description = "No job can be taken on right now")
  public ResponseEntity<ExchangeTradeRouteJobDto> replan(
      @NotNull @Valid @RequestBody ExchangeTradeRouteReplanDto body,
      @NotNull Authentication authentication) {
    return ResponseEntity.accepted()
        .body(
            edits.replan(
                body, ExchangeCaller.of((SubjectAuthentication) authentication), authentication));
  }

  /**
   * Searches better stops around the pinned ones.
   *
   * @param body the step
   * @param authentication the acting member and client
   * @return the job
   */
  @NotNull
  @PostMapping("/optimise")
  @PreAuthorize("@exchangeGate.allows('exchange.traderoutes.plan', authentication)")
  @Operation(
      summary = "Exchange: search better stops around the pinned ones",
      description = "Gateway-only. The client's one search per member.")
  @ApiResponse(responseCode = "202", description = "The job, waiting, running or answered")
  @ApiResponse(responseCode = "400", description = "The step does not fit its route")
  @ApiResponse(responseCode = "403", description = "A hangar ship or loadout it may not read")
  @ApiResponse(responseCode = "404", description = "The base expired")
  @ApiResponse(responseCode = "409", description = "The base is no route a step can use")
  @ApiResponse(responseCode = "429", description = "The member started too many jobs")
  @ApiResponse(responseCode = "503", description = "No job can be taken on right now")
  public ResponseEntity<ExchangeTradeRouteJobDto> optimise(
      @NotNull @Valid @RequestBody ExchangeTradeRouteOptimiseDto body,
      @NotNull Authentication authentication) {
    return ResponseEntity.accepted()
        .body(
            edits.optimise(
                body, ExchangeCaller.of((SubjectAuthentication) authentication), authentication));
  }

  /**
   * Ranks the terminals for one more stop.
   *
   * @param body the step
   * @param authentication the acting member and client
   * @return the job
   */
  @NotNull
  @PostMapping("/candidates")
  @PreAuthorize("@exchangeGate.allows('exchange.traderoutes.plan', authentication)")
  @Operation(
      summary = "Exchange: rank the terminals for one more stop",
      description = "Gateway-only. Without a base it starts a route built by hand.")
  @ApiResponse(responseCode = "202", description = "The job, waiting, running or answered")
  @ApiResponse(responseCode = "400", description = "The step does not fit its route")
  @ApiResponse(responseCode = "403", description = "A hangar ship or loadout it may not read")
  @ApiResponse(responseCode = "404", description = "The base expired")
  @ApiResponse(responseCode = "409", description = "The base is no route a step can use")
  @ApiResponse(responseCode = "429", description = "The member started too many jobs")
  @ApiResponse(responseCode = "503", description = "No job can be taken on right now")
  public ResponseEntity<ExchangeTradeRouteJobDto> candidates(
      @NotNull @Valid @RequestBody ExchangeTradeRouteCandidatesDto body,
      @NotNull Authentication authentication) {
    return ResponseEntity.accepted()
        .body(
            edits.candidates(
                body, ExchangeCaller.of((SubjectAuthentication) authentication), authentication));
  }

  /**
   * Lists what else a stop can load.
   *
   * @param body the step
   * @param authentication the acting member and client
   * @return the job
   */
  @NotNull
  @PostMapping("/alternatives")
  @PreAuthorize("@exchangeGate.allows('exchange.traderoutes.plan', authentication)")
  @Operation(
      summary = "Exchange: list what else a stop can load",
      description = "Gateway-only. While the rest of the plan stays.")
  @ApiResponse(responseCode = "202", description = "The job, waiting, running or answered")
  @ApiResponse(responseCode = "400", description = "The step does not fit its route")
  @ApiResponse(responseCode = "403", description = "A hangar ship or loadout it may not read")
  @ApiResponse(responseCode = "404", description = "The base expired")
  @ApiResponse(responseCode = "409", description = "The base is no route a step can use")
  @ApiResponse(responseCode = "429", description = "The member started too many jobs")
  @ApiResponse(responseCode = "503", description = "No job can be taken on right now")
  public ResponseEntity<ExchangeTradeRouteJobDto> alternatives(
      @NotNull @Valid @RequestBody ExchangeTradeRouteAlternativesDto body,
      @NotNull Authentication authentication) {
    return ResponseEntity.accepted()
        .body(
            edits.alternatives(
                body, ExchangeCaller.of((SubjectAuthentication) authentication), authentication));
  }
}
