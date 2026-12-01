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
import de.greluc.krt.profit.basetool.frontend.hangar.model.LoanerBulkVisibilityRequestDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.LoanerRequestDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.LoanerVisibilityRequestDto;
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
 * Frontend proxy of the loaner writes in „Meine Schiffe": the dialog „Loaner bearbeiten"
 * (REQ-HANGAR-042) and hiding and showing loaners, one at a time and for a selection
 * (REQ-HANGAR-044). Each forwards to the backend's loaner paths and ends in the in-place table
 * swap.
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

  /**
   * Hides or shows one of the caller's loaners (REQ-HANGAR-044).
   *
   * @param id the loaner
   * @param request whether to hide or show it, as JSON
   * @return {@code 204} on success, {@code 422} with code {@code VALIDATION} without the flag, or
   *     the relayed backend {@code problem+json}
   */
  @PostMapping(value = "/{id}/visibility", headers = "X-Requested-With=XMLHttpRequest")
  public ResponseEntity<Object> changeLoanerVisibility(
      @PathVariable @NotNull UUID id, @RequestBody @Nullable LoanerVisibilityRequestDto request) {
    if (request == null || request.hidden() == null) {
      return HangarValidationProblem.response();
    }
    return relay(
        log,
        "change loaner visibility (ajax)",
        () -> {
          hangarClient.setLoanerVisibility(id, request);
          return ResponseEntity.noContent().build();
        });
  }

  /**
   * Hides or shows the loaners of a selection of the caller's hangar entries (REQ-HANGAR-044).
   *
   * @param request the selected entries and whether to hide or show their loaners, as JSON
   * @return {@code 200} with the changed and skipped counts, {@code 422} with code {@code
   *     VALIDATION} for an empty selection or without the flag, or the relayed backend {@code
   *     problem+json}
   */
  @PostMapping(value = "/bulk-visibility", headers = "X-Requested-With=XMLHttpRequest")
  public ResponseEntity<Object> bulkChangeLoanerVisibility(
      @RequestBody @Nullable LoanerBulkVisibilityRequestDto request) {
    if (LoanerVisibilityRequests.isIncomplete(request)) {
      return HangarValidationProblem.response();
    }
    return relay(
        log,
        "bulk change loaner visibility (ajax)",
        () ->
            ResponseEntity.ok(
                LoanerVisibilityRequests.orNone(hangarClient.bulkSetLoanerVisibility(request))));
  }
}
