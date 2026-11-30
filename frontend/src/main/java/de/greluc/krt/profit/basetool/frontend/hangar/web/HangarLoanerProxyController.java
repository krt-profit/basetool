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

package de.greluc.krt.profit.basetool.frontend.hangar.web;

import static de.greluc.krt.profit.basetool.frontend.kernel.web.BackendErrorResponses.relay;

import de.greluc.krt.profit.basetool.frontend.hangar.client.HangarBackendClient;
import de.greluc.krt.profit.basetool.frontend.hangar.model.LoanerRequestDto;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Frontend proxy of the dialog „Loaner bearbeiten" in „Meine Schiffe" (REQ-HANGAR-042): forwards
 * {@code POST /hangar/loaners/{id}/update} to the backend's {@code PUT /api/v1/hangar/loaners/{id}}
 * and answers {@code 204} for the in-place table swap.
 */
@Slf4j
@RestController
@RequestMapping("/hangar/loaners")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class HangarLoanerProxyController {

  /** Sends the loaner edit to the backend. */
  private final HangarBackendClient hangarClient;

  /**
   * Changes the location and the fitted mark of one of the caller's loaners.
   *
   * @param id the loaner
   * @param request the new location and fitted mark and the last-seen version as JSON
   * @return {@code 204} on success, {@code 422} with code {@code VALIDATION} without a version, or
   *     the relayed backend {@code problem+json}
   */
  @PostMapping(value = "/{id}/update", headers = "X-Requested-With=XMLHttpRequest")
  public ResponseEntity<Object> updateLoaner(
      @PathVariable @NotNull UUID id, @RequestBody @Nullable LoanerRequestDto request) {
    if (request == null || request.version() == null) {
      return HangarValidationProblem.response();
    }
    return relay(
        log,
        "update loaner (ajax)",
        () -> {
          hangarClient.updateLoaner(id, request);
          return ResponseEntity.noContent().build();
        });
  }
}
