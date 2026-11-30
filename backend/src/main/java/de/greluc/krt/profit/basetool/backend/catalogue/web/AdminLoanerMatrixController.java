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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerImpactDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixApplications;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixOverviewDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixOverviewService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixReadNow;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixReadResultDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixRevisionDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixWaitingDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerRevisionImpacts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerRollbackResultDto;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin-only surface of the page „Loaner-Matrix": the reads and revisions of the RSI loaner
 * article, "read now", the waiting revision and its release past the half-rows threshold, and the
 * rollback to an earlier kept revision with its dry run (REQ-HANGAR-025, REQ-HANGAR-026,
 * REQ-HANGAR-031, REQ-HANGAR-033, REQ-HANGAR-039).
 */
@RestController
@RequestMapping("/api/v1/catalog/admin/loaner-matrix")
@RequiredArgsConstructor
@PreAuthorize(Roles.HAS_ROLE_ADMIN)
public class AdminLoanerMatrixController {

  private final LoanerMatrixOverviewService overviewService;
  private final LoanerMatrixReadNow readNow;
  private final LoanerMatrixApplications applications;
  private final LoanerRevisionImpacts impacts;

  /**
   * Returns the last read, the next scheduled read, the waiting revision with its diff, the
   * revision in force, the kept revisions newest first with their states and the open texts of the
   * newest revision.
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

  /**
   * Returns the revision that waits, for the banner „Loaner-Matrix wartet".
   *
   * @return the waiting revision with its reason, or {@code 204} when none waits
   */
  @Operation(
      summary = "Read the waiting loaner matrix revision",
      description =
          "Admin-only. Returns the newest kept revision while it waits for text confirmations or"
              + " for an administrator past the half-rows threshold, with the number of open texts"
              + " and the revision that holds until then; 204 when none waits.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "A revision waits"),
    @ApiResponse(responseCode = "204", description = "No revision waits")
  })
  @GetMapping("/waiting")
  public @NotNull ResponseEntity<LoanerMatrixWaitingDto> waiting() {
    LoanerMatrixWaitingDto waiting = overviewService.waiting();
    return waiting == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(waiting);
  }

  /**
   * Applies the revision that waits past the half-rows threshold.
   *
   * @param id the revision the administrator confirmed
   * @return the revision, now in force
   */
  @Operation(
      summary = "Apply a loaner matrix revision past the half-rows threshold",
      description =
          "Admin-only. Applies the newest kept revision whose texts are all resolved but which"
              + " drops more than half of the applied revision's rows. Refused with 409 when that"
              + " revision no longer waits for an administrator.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Revision applied"),
    @ApiResponse(
        responseCode = "409",
        description = "The revision does not wait past the threshold")
  })
  @PostMapping("/revisions/{id}/apply")
  public @NotNull LoanerMatrixRevisionDto apply(@PathVariable @NotNull UUID id) {
    return applications.applyPastThreshold(id);
  }

  /**
   * Computes what putting an earlier kept revision in force again would do now, for the danger
   * confirmation of „Diese Revision anwenden".
   *
   * @param id the revision the administrator is about to apply again
   * @return the dry run: members touched, loaners added and removed, removed assigned ones
   */
  @Operation(
      summary = "Preview a loaner matrix rollback",
      description =
          "Admin-only. Computes, without writing anything, what applying the kept revision again"
              + " would do to the members' loaners now. Refused with 409 for the revision in"
              + " force, the pending revision or one with an open text.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Dry run returned"),
    @ApiResponse(responseCode = "404", description = "No such revision"),
    @ApiResponse(responseCode = "409", description = "The revision cannot be applied again")
  })
  @GetMapping("/revisions/{id}/impact")
  public @NotNull LoanerImpactDto rollbackImpact(@PathVariable @NotNull UUID id) {
    return impacts.rollback(id);
  }

  /**
   * Puts an earlier kept revision in force again.
   *
   * @param id the revision the administrator confirmed
   * @return the revision, now in force, with what the rollback did to the members' loaners
   */
  @Operation(
      summary = "Roll the loaner matrix back to a kept revision",
      description =
          "Admin-only. Puts a kept revision whose texts are all resolved in force again; it stays"
              + " until a newer revision applies. Refused with 409 for the revision in force, the"
              + " pending revision or one with an open text.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Revision in force again"),
    @ApiResponse(responseCode = "404", description = "No such revision"),
    @ApiResponse(responseCode = "409", description = "The revision cannot be applied again")
  })
  @PostMapping("/revisions/{id}/rollback")
  public @NotNull LoanerRollbackResultDto rollback(@PathVariable @NotNull UUID id) {
    return applications.rollback(id);
  }
}
