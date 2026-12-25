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
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutReportsCloseRequest;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutShareModeration;
import de.greluc.krt.profit.basetool.backend.loadout.internal.ReportedShareDto;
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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** REST endpoints with which administrators handle reported shares (REQ-LOADOUT-041). */
@RestController
@RequestMapping("/api/v1/loadouts/reported-shares")
@RequiredArgsConstructor
@PreAuthorize(Roles.HAS_ROLE_ADMIN)
@Tag(name = "Reported loadouts", description = "Shared loadouts members reported.")
@SecurityRequirement(name = "bearer-jwt")
public class LoadoutShareReportController {

  private static final String DEFAULT_PAGE_SIZE = "50";
  private static final int MAX_PAGE_SIZE = 100;

  private final LoadoutShareModeration moderation;

  /**
   * Lists the loadouts with open reports, the longest waiting first.
   *
   * @param page the page, from 0
   * @param size how many loadouts a page holds
   * @return the loadouts of the page
   */
  @GetMapping
  @Operation(
      summary = "List the shared loadouts with open reports, the longest waiting first.",
      description = "One row per loadout, with its earliest open report and their number.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The loadouts of the page."),
    @ApiResponse(responseCode = "400", description = "The page or its size is out of range.")
  })
  public PageResponse<ReportedShareDto> listReportedShares(
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = DEFAULT_PAGE_SIZE) @Min(1) @Max(MAX_PAGE_SIZE) int size) {
    return PageResponse.of(moderation.list(PageRequest.of(page, size)));
  }

  /**
   * Closes every open report on a loadout.
   *
   * @param loadoutId the loadout, which may be gone
   * @param request the outcome and how many open reports the administrator saw
   */
  @PostMapping("/{loadoutId}/close")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(
      summary = "Close every open report on a shared loadout.",
      description = "The share goes on. No one is told of the outcome.")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "The reports are closed."),
    @ApiResponse(responseCode = "404", description = "No report on the loadout is open."),
    @ApiResponse(responseCode = "409", description = "Another number of reports is open.")
  })
  public void closeLoadoutShareReports(
      @PathVariable UUID loadoutId, @Valid @RequestBody LoadoutReportsCloseRequest request) {
    moderation.close(loadoutId, request);
  }

  /**
   * Ends the share of a member's loadout, reported or not.
   *
   * @param loadoutId the loadout
   */
  @DeleteMapping("/{loadoutId}/share")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(
      summary = "End the share of a member's loadout, reported or not.",
      description = "The owner is told and may share it again. Open reports stay open.")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "The loadout is not shared."),
    @ApiResponse(responseCode = "404", description = "There is no such loadout.")
  })
  public void endReportedShare(@PathVariable UUID loadoutId) {
    moderation.endShare(loadoutId);
  }
}
