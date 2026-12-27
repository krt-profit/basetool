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

package de.greluc.krt.profit.basetool.backend.operation.web;

import de.greluc.krt.profit.basetool.backend.operation.internal.OperationMissionRoutesDto;
import de.greluc.krt.profit.basetool.backend.operation.internal.OperationRoutesService;
import de.greluc.krt.profit.basetool.backend.traderoute.api.ClosesWithRouteTool;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Shows the trade routes of an operation's missions, for reading only (REQ-TRADE-104). */
@RestController
@RequestMapping("/api/v1/operations/{id}/trade-routes")
@ClosesWithRouteTool
@RequiredArgsConstructor
@Tag(name = "Operations")
public class OperationRoutesController {

  private final OperationRoutesService service;

  /**
   * Lists the trade routes of the operation's missions.
   *
   * @param id the operation
   * @return the missions the caller may see that hold routes, the earliest first
   */
  @GetMapping
  @PreAuthorize("hasAnyRole('KRT_MEMBER','ADMIN') and @operationAccessPolicy.canSeeOperation(#id)")
  @Operation(
      summary = "List the trade routes of an operation's missions.",
      description = "Left out are missions the caller may not see and missions without a route.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The missions with their routes."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller may not see the operation."),
    @ApiResponse(
        responseCode = "404",
        description = "The tool is off or there is no such operation.")
  })
  public List<OperationMissionRoutesDto> listOperationRoutes(@PathVariable UUID id) {
    return service.routesOf(id);
  }
}
