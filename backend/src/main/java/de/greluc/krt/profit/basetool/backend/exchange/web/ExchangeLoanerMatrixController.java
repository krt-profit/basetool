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
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLoanerMatrixService;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoanerMatrixDto;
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
 * The loaner matrix for an exchange client, reachable only from the ingest gateway (REQ-XCH-059).
 */
@RestController
@RequestMapping("/api/v1/exchange/loaner-matrix")
@RequiredArgsConstructor
@Tag(
    name = "Exchange — loaner matrix",
    description = "The loaner pairs the Basetool grants and the possible loaners of the article")
public class ExchangeLoanerMatrixController {

  /** Reads the matrix. */
  private final ExchangeLoanerMatrixService matrixService;

  /**
   * Returns the pairs the Basetool grants and every resolved pair of the applied revision.
   *
   * @param authentication the relayed acting member the gate admitted
   * @return the matrix, the same for every member
   */
  @NotNull
  @GetMapping
  @PreAuthorize("@exchangeGate.allows('exchange.hangar.read', authentication)")
  @Operation(
      summary = "Exchange: the loaner matrix",
      description = "Gateway-only. The granted pairs and the possible loaners, by granting type.")
  @ApiResponse(responseCode = "200", description = "The matrix")
  public ResponseEntity<ExchangeLoanerMatrixDto> loanerMatrix(
      @NotNull Authentication authentication) {
    return ResponseEntity.ok(
        matrixService.matrix(ExchangeCaller.of((SubjectAuthentication) authentication)));
  }
}
