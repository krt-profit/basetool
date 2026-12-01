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

package de.greluc.krt.profit.basetool.ingest.web;

import static de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes.GATEWAY;
import static de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes.LOANER_MATRIX;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * The loaner matrix (REQ-XCH-059), relayed to the backend and checked against its schema. The route
 * scope {@code exchange.hangar.read} is checked by the gate before the handler runs.
 */
@RestController
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class ExchangeLoanerMatrixController {

  /** The schema of the loaner matrix. */
  static final String LOANER_MATRIX_SCHEMA = "loaner-matrix.schema.json";

  /** Relays the read and turns the backend's answer or a refusal into the client's. */
  private final ExchangeRelayResponses responses;

  /**
   * Returns the pairs the Basetool grants and the possible loaners, by granting ship type.
   *
   * @param request the admitted request
   * @param acceptLanguage the caller's language
   * @return the matrix or a problem
   */
  @GetMapping(GATEWAY + LOANER_MATRIX)
  @PreAuthorize("isAuthenticated()")
  public @NotNull ResponseEntity<?> loanerMatrix(
      @NotNull HttpServletRequest request,
      @Nullable @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false)
          String acceptLanguage) {
    return responses.read(LOANER_MATRIX, LOANER_MATRIX_SCHEMA, request, acceptLanguage);
  }
}
