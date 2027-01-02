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

import de.greluc.krt.profit.basetool.backend.platform.api.CurrentUserId;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.choice.RouteChoices;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.choice.RouteChoicesResponse;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.choice.ShipChoices;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.choice.ShipChoicesResponse;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.choice.ShipChoicesResponse.OwnShipChoice;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Lists what a member can pick when they fill a route request (REQ-TRADE-073). */
@RestController
@RequestMapping("/api/v1/trade-routes/choices")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('KRT_MEMBER','ADMIN')")
@Tag(name = "Trade routes", description = "Trade routes over the commodity terminals.")
@SecurityRequirement(name = "bearer-jwt")
public class RouteChoicesController {

  private final RouteChoices choices;
  private final ShipChoices ships;

  /**
   * Lists what a request can name and its limits.
   *
   * @return the terminals, commodities, groups, star systems and jump connections on offer
   */
  @GetMapping
  @Operation(summary = "List what a route request can name, and its limits.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The choices of the current route data."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no member."),
    @ApiResponse(responseCode = "404", description = "The route tool is switched off.")
  })
  public RouteChoicesResponse readRouteChoices() {
    return choices.list();
  }

  /**
   * Lists the ships the caller can plan with.
   *
   * @param memberId the caller
   * @param summary whether to defer stored loadouts until the member selects a ship
   * @return their hangar ships and the ship types on offer
   */
  @GetMapping("/ships")
  @Operation(
      summary = "List the ships the caller can plan a route with.",
      description =
          "With summary=true, replace stored outfits with their cargo eligibility. Active and"
              + " factory outfits remain available.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The hangar ships and the ship types."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no member."),
    @ApiResponse(responseCode = "404", description = "The route tool is switched off.")
  })
  public ShipChoicesResponse readRouteShipChoices(
      @CurrentUserId UUID memberId, @RequestParam(defaultValue = "false") boolean summary) {
    return ships.list(memberId, summary);
  }

  /**
   * Reads one ship with all its loadouts.
   *
   * @param memberId the caller
   * @param shipId the selected hangar ship
   * @return the member's ship with its current outfits
   */
  @GetMapping("/ships/{shipId}")
  @Operation(
      summary = "Read a visible hangar ship with its route loadouts.",
      description = "Returns all outfits for one eligible ship in the caller's visible hangar.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The selected ship and its outfits."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no member."),
    @ApiResponse(responseCode = "404", description = "Ship unavailable or route tool switched off.")
  })
  public OwnShipChoice readRouteShip(@CurrentUserId UUID memberId, @PathVariable UUID shipId) {
    return ships.detail(memberId, shipId);
  }
}
