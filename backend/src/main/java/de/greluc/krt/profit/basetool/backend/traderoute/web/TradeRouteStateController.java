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

import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteStateResponse;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteSwitch;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlightEnding;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Tells whether the route tool is switched on, whatever the switch (REQ-TRADE-167). */
@RestController
@AnswersWhileSwitchedOff
@RequestMapping("/api/v1/trade-routes/state")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('KRT_MEMBER','ADMIN')")
@Tag(name = "Trade routes", description = "Trade routes over the commodity terminals.")
@SecurityRequirement(name = "bearer-jwt")
public class TradeRouteStateController {

  private final TradeRouteSwitch tool;

  /**
   * Reads the switch and the limits the lists of routes and ended flights show.
   *
   * @return whether the route tool is switched on, and the limits
   */
  @GetMapping
  @Operation(summary = "Read whether the route tool is switched on.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The state of the switch."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no member.")
  })
  public TradeRouteStateResponse readTradeRouteState() {
    return new TradeRouteStateResponse(
        tool.isEnabled(), SavedRouteService.MAX_PER_MEMBER, FlightEnding.MOST_KEPT);
  }
}
