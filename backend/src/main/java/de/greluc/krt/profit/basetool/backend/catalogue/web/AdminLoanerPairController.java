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

package de.greluc.krt.profit.basetool.backend.catalogue.web;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerPairOverrides;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerPairWriteResultDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerPairsDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerPairsService;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin-only surface of the tab „Paare" of the page „Loaner-Matrix": the granting types with their
 * pairs and the per-pair override (REQ-HANGAR-038, REQ-HANGAR-040).
 */
@RestController
@RequestMapping("/api/v1/catalog/admin/loaner-matrix/pairs")
@RequiredArgsConstructor
@PreAuthorize(Roles.HAS_ROLE_ADMIN)
public class AdminLoanerPairController {

  private final LoanerPairsService pairs;
  private final LoanerPairOverrides overrides;

  /**
   * Returns every granting type with its pairs.
   *
   * @return the tab „Paare"
   */
  @Operation(
      summary = "Read the loaner pairs",
      description =
          "Admin-only. Returns every concept ship and every type an override names as granting,"
              + " each with the pairs the applied revision names for it and its overridden pairs:"
              + " the source, the setting with its own version, whether the pair grants now and"
              + " the flags of the page.")
  @ApiResponses({@ApiResponse(responseCode = "200", description = "Pairs returned")})
  @GetMapping
  public @NotNull LoanerPairsDto loanerPairs() {
    return pairs.pairs();
  }

  /**
   * Sets or clears the override of one pair.
   *
   * @param request the pair, the setting and the counter the page last showed
   * @return the pair after the write, with what it did to the members' loaners
   */
  @Operation(
      summary = "Set a loaner pair override",
      description =
          "Admin-only. Sets a pair to AUTOMATIC, GRANT or DO_NOT_GRANT; it takes effect at once"
              + " and brings the members' loaners in line. GRANT needs a concept ship granting a"
              + " flight-ready game type the applied revision does not name; DO_NOT_GRANT needs a"
              + " pair it names. A stale version answers 409, a broken entry check 400.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Override written"),
    @ApiResponse(responseCode = "400", description = "An entry check refused the setting"),
    @ApiResponse(responseCode = "409", description = "The pair changed meanwhile")
  })
  @PutMapping
  public @NotNull LoanerPairWriteResultDto setLoanerPairOverride(
      @RequestBody @Valid @NotNull LoanerPairOverrideRequest request) {
    return overrides.set(
        request.shipTypeId(), request.loanerTypeId(), request.setting(), request.version());
  }
}
