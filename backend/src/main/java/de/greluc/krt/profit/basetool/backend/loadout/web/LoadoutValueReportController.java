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

package de.greluc.krt.profit.basetool.backend.loadout.web;

import de.greluc.krt.profit.basetool.backend.kernel.PageResponse;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutValueKind;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutValueModeration;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutValueReportRequest;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutValueReportService;
import de.greluc.krt.profit.basetool.backend.loadout.internal.ReportedValue;
import de.greluc.krt.profit.basetool.backend.loadout.internal.ReportedValueDto;
import de.greluc.krt.profit.basetool.backend.loadout.internal.ValueReportDto;
import de.greluc.krt.profit.basetool.backend.loadout.internal.ValueReportsCloseRequest;
import de.greluc.krt.profit.basetool.backend.platform.api.CurrentUserId;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** REST endpoints for reports about wrong values of the calculator (REQ-LCALC-009). */
@RestController
@RequestMapping("/api/v1/loadouts")
@RequiredArgsConstructor
@Tag(name = "Reported values", description = "Values of the calculator members reported as wrong.")
@SecurityRequirement(name = "bearer-jwt")
public class LoadoutValueReportController {

  private static final String DEFAULT_PAGE_SIZE = "50";
  private static final int MAX_PAGE_SIZE = 100;

  private final LoadoutValueReportService reports;
  private final LoadoutValueModeration moderation;

  /**
   * Reports a wrong value of an own loadout.
   *
   * @param loadoutId the loadout
   * @param request the value, the number the game showed and the slots as the editor holds them
   * @param userId the caller, from the token
   */
  @PostMapping("/{loadoutId}/value-reports")
  @PreAuthorize("isAuthenticated()")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(
      summary = "Report a wrong value of an own loadout.",
      description = "The backend computes the calculator's value itself. No value changes.")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "The report is stored."),
    @ApiResponse(
        responseCode = "400",
        description = "LOADOUT_REPORT_TEXT_NOT_ALLOWED or a refused slot."),
    @ApiResponse(responseCode = "404", description = "The caller has no such loadout."),
    @ApiResponse(
        responseCode = "409",
        description = "LOADOUT_VALUE_NOT_STATED: the calculator states no such value."),
    @ApiResponse(
        responseCode = "429",
        description = "The hour's reports are spent; Retry-After says when the next is allowed.")
  })
  public void reportLoadoutValue(
      @PathVariable UUID loadoutId,
      @Valid @RequestBody LoadoutValueReportRequest request,
      @CurrentUserId UUID userId) {
    reports.report(userId, loadoutId, request);
  }

  /**
   * Lists the values with open reports.
   *
   * @param page the page, from 0
   * @param size how many values a page holds
   * @return the values of the page
   */
  @GetMapping("/reported-values")
  @PreAuthorize(Roles.HAS_ROLE_ADMIN)
  @Operation(
      summary = "List the values with open reports, the longest waiting first.",
      description = "One row per value, ship type, Build and formula version.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The values of the page."),
    @ApiResponse(responseCode = "400", description = "The page or its size is out of range.")
  })
  public PageResponse<ReportedValueDto> listReportedValues(
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = DEFAULT_PAGE_SIZE) @Min(1) @Max(MAX_PAGE_SIZE) int size) {
    return PageResponse.of(moderation.list(PageRequest.of(page, size)));
  }

  /**
   * Lists the open reports of one value.
   *
   * @param shipTypeId the ship type
   * @param value the value
   * @param buildVersion the Build
   * @param formulaVersion the version of the formula contract
   * @param page the page, from 0
   * @param size how many reports a page holds
   * @return the reports of the page
   */
  @GetMapping("/reported-values/reports")
  @PreAuthorize(Roles.HAS_ROLE_ADMIN)
  @Operation(
      summary = "List the open reports of one value, the oldest first.",
      description = "Each with its reporter, both numbers and the parts it was computed from.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The reports of the page."),
    @ApiResponse(responseCode = "400", description = "A parameter is missing or out of range.")
  })
  public PageResponse<ValueReportDto> listValueReports(
      @RequestParam UUID shipTypeId,
      @RequestParam LoadoutValueKind value,
      @RequestParam String buildVersion,
      @RequestParam int formulaVersion,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = DEFAULT_PAGE_SIZE) @Min(1) @Max(MAX_PAGE_SIZE) int size) {
    return PageResponse.of(
        moderation.reportsOf(
            new ReportedValue(shipTypeId, value, buildVersion, formulaVersion),
            PageRequest.of(page, size)));
  }

  /**
   * Closes every open report of one value.
   *
   * @param request the value, the outcome and how many open reports the administrator saw
   */
  @PostMapping("/reported-values/close")
  @PreAuthorize(Roles.HAS_ROLE_ADMIN)
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(
      summary = "Close every open report of one value.",
      description = "Changes no value. Rejecting takes the mark of a disputed value away.")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "The reports are closed."),
    @ApiResponse(responseCode = "404", description = "No report of the value is open."),
    @ApiResponse(responseCode = "409", description = "Another number of reports is open.")
  })
  public void closeLoadoutValueReports(@Valid @RequestBody ValueReportsCloseRequest request) {
    moderation.close(request);
  }
}
