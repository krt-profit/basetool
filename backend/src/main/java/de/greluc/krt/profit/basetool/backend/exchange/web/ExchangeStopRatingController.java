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
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeStopRatingService;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeStopRatingReportsDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeStopRatingReportsDto.ExchangeStopRatingReportDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeStopRatingWriteDto.ExchangeStopRatingDeletedDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeStopRatingWriteDto.ExchangeStopRatingNewDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeStopRatingsDto;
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

/** The stop ratings and the member's own reports for an exchange client (REQ-TXCH-017). */
@RestController
@RequestMapping("/api/v1/exchange/trade-routes/stop-ratings")
@RequiredArgsConstructor
@Tag(name = "Exchange — trade routes", description = "Trade routes for the member's clients")
public class ExchangeStopRatingController {

  private final ExchangeStopRatingService ratings;

  /**
   * Shows what the members' reports add up to.
   *
   * @return the aggregates
   */
  @NotNull
  @GetMapping
  @PreAuthorize("@exchangeGate.allows('exchange.stopratings.read', authentication)")
  @Operation(
      summary = "Exchange: read the stop ratings",
      description = "Gateway-only. The aggregates per place and terminal; none names who reported.")
  @ApiResponse(responseCode = "200", description = "The aggregates")
  public ResponseEntity<ExchangeStopRatingsDto> aggregates() {
    return ResponseEntity.ok(ratings.aggregates());
  }

  /**
   * Lists the member's own reports.
   *
   * @param authentication the acting member and client
   * @return the reports, the newest first
   */
  @NotNull
  @GetMapping("/mine")
  @PreAuthorize("@exchangeGate.allows('exchange.stopratings.read', authentication)")
  @Operation(
      summary = "Exchange: list my stop reports",
      description = "Gateway-only. The reports that still count, the newest first.")
  @ApiResponse(responseCode = "200", description = "The reports")
  public ResponseEntity<ExchangeStopRatingReportsDto> own(@NotNull Authentication authentication) {
    return ResponseEntity.ok(ratings.own(caller(authentication)));
  }

  /**
   * Reports what the member observed at a stop.
   *
   * @param body the report
   * @param authentication the acting member and client
   * @return the stored report
   */
  @NotNull
  @PostMapping("/reports")
  @PreAuthorize("@exchangeGate.allows('exchange.stopratings.write', authentication)")
  @Operation(
      summary = "Exchange: report a stop",
      description =
          "Gateway-only. A second report on the same object on the same UTC day replaces the"
              + " first.")
  @ApiResponse(responseCode = "200", description = "The stored report")
  @ApiResponse(responseCode = "400", description = "Malformed, unknown or not traded there")
  @ApiResponse(responseCode = "429", description = "The hour's reports are used up")
  public ResponseEntity<ExchangeStopRatingReportDto> report(
      @NotNull @Valid @RequestBody ExchangeStopRatingNewDto body,
      @NotNull Authentication authentication) {
    return ResponseEntity.ok(ratings.report(caller(authentication), body));
  }

  /**
   * Deletes one of the member's reports.
   *
   * @param id the report
   * @param authentication the acting member and client
   * @return the id it had
   */
  @NotNull
  @PostMapping("/reports/{id}/delete")
  @PreAuthorize("@exchangeGate.allows('exchange.stopratings.write', authentication)")
  @Operation(
      summary = "Exchange: delete one of my stop reports",
      description = "Gateway-only. The aggregate follows with the next data version.")
  @ApiResponse(responseCode = "200", description = "The report is gone")
  @ApiResponse(responseCode = "404", description = "Unknown or foreign report")
  public ResponseEntity<ExchangeStopRatingDeletedDto> delete(
      @NotNull @PathVariable UUID id, @NotNull Authentication authentication) {
    return ResponseEntity.ok(ratings.delete(caller(authentication), id));
  }

  @NotNull
  private static ExchangeCaller caller(@NotNull Authentication authentication) {
    return ExchangeCaller.of((SubjectAuthentication) authentication);
  }
}
