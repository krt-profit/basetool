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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixOverviewDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixOverviewService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixReadNow;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixReadResultDto;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin-only surface of the page „Loaner-Matrix": the reads and revisions of the RSI loaner
 * article, and "read now" (REQ-HANGAR-025, REQ-HANGAR-026).
 */
@RestController
@RequestMapping("/api/v1/catalog/admin/loaner-matrix")
@RequiredArgsConstructor
@PreAuthorize(Roles.HAS_ROLE_ADMIN)
public class AdminLoanerMatrixController {

  private final LoanerMatrixOverviewService overviewService;
  private final LoanerMatrixReadNow readNow;

  /**
   * Returns the last read, the next scheduled read, the kept revisions newest first and the open
   * texts of the newest revision.
   *
   * @return the tab „Revisionen"
   */
  @Operation(
      summary = "Read the loaner matrix revisions",
      description =
          "Admin-only. Returns the newest read attempt of the RSI loaner article, the next "
              + "scheduled read, the kept revisions newest first without their raw bodies, the "
              + "number of texts and the newest revision's open texts with their proposals.")
  @ApiResponses({@ApiResponse(responseCode = "200", description = "Revisions returned")})
  @GetMapping
  public @NotNull LoanerMatrixOverviewDto overview() {
    return overviewService.overview();
  }

  /**
   * Reads the RSI loaner article at once, conditionally like the scheduled read.
   *
   * @return what the read came to
   */
  @Operation(
      summary = "Read the RSI loaner article now",
      description =
          "Admin-only. Reads the article conditionally with the stored ETag and records the"
              + " attempt; the outcome is NEW_REVISION, UNCHANGED, RESHAPED or FAILED. Refused"
              + " while a catalogue sync or import runs.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Read ran, outcome returned"),
    @ApiResponse(responseCode = "409", description = "A catalogue sync or import is running")
  })
  @PostMapping("/read")
  public @NotNull LoanerMatrixReadResultDto read() {
    return readNow.readNow();
  }
}
