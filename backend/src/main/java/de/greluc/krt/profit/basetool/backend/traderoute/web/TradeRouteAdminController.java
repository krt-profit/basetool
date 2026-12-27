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

package de.greluc.krt.profit.basetool.backend.traderoute.web;

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeDataJob;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteSettingsResponse;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteSettingsService;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteSettingsUpdateRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.datajob.RouteDataJobs;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The admin side of the route tool: its switch and the jobs behind its data (REQ-TRADE-167). */
@RestController
@AnswersWhileSwitchedOff
@RequestMapping("/api/v1/trade-routes/admin")
@RequiredArgsConstructor
@PreAuthorize(Roles.HAS_ROLE_ADMIN)
@Tag(name = "Trade routes", description = "Trade routes over the commodity terminals.")
@SecurityRequirement(name = "bearer-jwt")
public class TradeRouteAdminController {

  private final TradeRouteSettingsService settings;
  private final RouteDataJobs jobs;

  /**
   * Reads the switch.
   *
   * @return the switch and its version
   */
  @GetMapping("/settings")
  @Operation(summary = "Read the switch of the route tool.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The switch and its version."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no administrator.")
  })
  public TradeRouteSettingsResponse readTradeRouteSettings() {
    return settings.read();
  }

  /**
   * Sets the switch.
   *
   * @param request the switch and the version the caller last saw
   * @return the switch and its new version
   */
  @PutMapping("/settings")
  @Operation(summary = "Switch the route tool on or off.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The stored switch and its version."),
    @ApiResponse(responseCode = "400", description = "Validation failed."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no administrator."),
    @ApiResponse(responseCode = "409", description = "The version is stale.")
  })
  public TradeRouteSettingsResponse updateTradeRouteSettings(
      @Valid @RequestBody TradeRouteSettingsUpdateRequest request) {
    return settings.update(request);
  }

  /**
   * Lists the scheduled jobs that keep the route data current; they run whatever the switch.
   *
   * @return the jobs with their last run
   */
  @GetMapping("/jobs")
  @Operation(summary = "List the scheduled jobs that keep the route data current.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The jobs with their last run."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no administrator.")
  })
  public List<TradeDataJob> listTradeDataJobs() {
    return jobs.list();
  }
}
