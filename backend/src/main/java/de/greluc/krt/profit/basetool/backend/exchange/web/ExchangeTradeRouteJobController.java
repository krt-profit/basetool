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
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeTradeRouteJobService;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteJobDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteRequestDto;
import de.greluc.krt.profit.basetool.backend.platform.api.SubjectAuthentication;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The route jobs of an exchange client (REQ-TXCH-009 to REQ-TXCH-012). */
@RestController
@RequestMapping("/api/v1/exchange/trade-routes/jobs")
@RequiredArgsConstructor
@Tag(name = "Exchange — trade routes", description = "Trade routes for the member's clients")
public class ExchangeTradeRouteJobController {

  private final ExchangeTradeRouteJobService jobs;

  /**
   * Starts a search for the best routes.
   *
   * @param body what is searched for
   * @param authentication the acting member and client
   * @return the job
   */
  @NotNull
  @PostMapping("/search")
  @PreAuthorize("@exchangeGate.allows('exchange.traderoutes.plan', authentication)")
  @Operation(
      summary = "Exchange: search the best trade routes",
      description =
          "Gateway-only. The web's search under the web's validation and budget. A hangar ship also"
              + " needs the capability to read the hangar.")
  @ApiResponse(responseCode = "202", description = "The job, waiting, running or answered")
  @ApiResponse(responseCode = "400", description = "The request cannot be answered")
  @ApiResponse(
      responseCode = "403",
      description = "A hangar ship or loadout the client may not read")
  @ApiResponse(responseCode = "429", description = "The member started too many jobs")
  @ApiResponse(responseCode = "503", description = "No search can be taken on right now")
  public ResponseEntity<ExchangeTradeRouteJobDto> search(
      @NotNull @Valid @RequestBody ExchangeTradeRouteRequestDto body,
      @NotNull Authentication authentication) {
    return ResponseEntity.accepted()
        .body(
            jobs.search(
                body, ExchangeCaller.of((SubjectAuthentication) authentication), authentication));
  }

  /**
   * Reads a job.
   *
   * @param id the job
   * @param authentication the acting member and client
   * @return the job as it stands
   */
  @NotNull
  @GetMapping("/{id}")
  @PreAuthorize("@exchangeGate.allows('exchange.traderoutes.plan', authentication)")
  @Operation(
      summary = "Exchange: read a trade-route job",
      description =
          "Gateway-only. The best result so far while a search runs. A job of another member or"
              + " client answers like an unknown one.")
  @ApiResponse(responseCode = "200", description = "The job")
  @ApiResponse(responseCode = "403", description = "A hangar ship the client may not read")
  @ApiResponse(responseCode = "404", description = "No such job, or it expired")
  public ResponseEntity<ExchangeTradeRouteJobDto> read(
      @NotNull @PathVariable UUID id, @NotNull Authentication authentication) {
    return ResponseEntity.ok(
        jobs.read(id, ExchangeCaller.of((SubjectAuthentication) authentication), authentication));
  }

  /**
   * Stops a job, which keeps the best route it found.
   *
   * @param id the job
   * @param authentication the acting member and client
   * @return the job as it stands
   */
  @NotNull
  @PostMapping("/{id}/stop")
  @PreAuthorize("@exchangeGate.allows('exchange.traderoutes.plan', authentication)")
  @Operation(
      summary = "Exchange: stop a trade-route job",
      description = "Gateway-only. An ended job answers its state.")
  @ApiResponse(responseCode = "200", description = "The job")
  @ApiResponse(responseCode = "403", description = "A hangar ship the client may not read")
  @ApiResponse(responseCode = "404", description = "No such job, or it expired")
  public ResponseEntity<ExchangeTradeRouteJobDto> stop(
      @NotNull @PathVariable UUID id, @NotNull Authentication authentication) {
    return ResponseEntity.ok(
        jobs.stop(id, ExchangeCaller.of((SubjectAuthentication) authentication), authentication));
  }
}
