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

import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.internal.ComparableLoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutComparisonService;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutShareReportRequest;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutShareReportService;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutTakeOverRequest;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutTakeOverService;
import de.greluc.krt.profit.basetool.backend.loadout.internal.SharedLoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.internal.SharedLoadoutRequest;
import de.greluc.krt.profit.basetool.backend.loadout.internal.SharedLoadoutService;
import de.greluc.krt.profit.basetool.backend.loadout.internal.TakeOverShipDto;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import de.greluc.krt.profit.basetool.backend.platform.api.CurrentUserId;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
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

/**
 * Opens a shared loadout for any signed-in member with its code and takes it over (REQ-LOADOUT-037,
 * REQ-LOADOUT-039). The code travels in the body only, never in a path or a query string
 * (REQ-TRADE-088).
 */
@RestController
@RequestMapping("/api/v1/loadouts/shared")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Tag(name = "Loadouts", description = "The loadouts a member keeps for the ships of their hangar.")
@SecurityRequirement(name = "bearer-jwt")
public class SharedLoadoutController {

  private final SharedLoadoutService service;
  private final LoadoutComparisonService comparisons;
  private final LoadoutTakeOverService takeOver;
  private final LoadoutShareReportService reports;
  private final AuthHelperService authHelperService;

  /**
   * Reads a shared loadout.
   *
   * @param request the code as typed and the own loadout to compare with
   * @param userId the caller, from the token
   * @return the loadout as it is now, without its private fields
   */
  @PostMapping
  @Operation(
      summary = "Read a shared loadout by its code.",
      description =
          "Every call costs one token of the member's budget for lookups. The answer never tells"
              + " how the owner got a part; only an administrator reads the owner. It is compared"
              + " with an own loadout of the ship type on request; another one gives no basis.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The loadout with its values."),
    @ApiResponse(
        responseCode = "404",
        description =
            "The code opens no loadout; a malformed, ended or route code answers the same."),
    @ApiResponse(
        responseCode = "429",
        description = "The budget is spent; Retry-After says when it is back.")
  })
  public SharedLoadoutDto readSharedLoadout(
      @Valid @RequestBody SharedLoadoutRequest request, @CurrentUserId UUID userId) {
    return service.read(
        request.code(), userId, authHelperService.isAdmin(), request.basisLoadoutId());
  }

  /**
   * Lists the caller's stored loadouts of a ship type.
   *
   * @param shipTypeId the ship type of the share
   * @param userId the caller, from the token
   * @return the loadouts a shared one can be compared with, by name
   */
  @GetMapping("/comparable")
  @Operation(summary = "List the own loadouts that a shared loadout can be compared with.")
  @ApiResponse(responseCode = "200", description = "The loadouts by name, empty without one.")
  public List<ComparableLoadoutDto> listLoadoutsComparableWithShare(
      @RequestParam UUID shipTypeId, @CurrentUserId UUID userId) {
    return comparisons.comparableOfType(userId, shipTypeId);
  }

  /**
   * Admits a page that shows a share to the room that announces its changes.
   *
   * @param shareId the share's id, as the read with its code gave it
   */
  @GetMapping("/{shareId}/access")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(
      summary = "Check that a share still runs.",
      description =
          "Takes the share's own id, which only a read with the code tells. Admits an open page to"
              + " the room that announces changes.")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "The share runs."),
    @ApiResponse(
        responseCode = "404",
        description =
            "No such share; an ended one, a loadout's id and an unknown id answer the same.")
  })
  public void checkSharedLoadoutAccess(@PathVariable UUID shareId) {
    service.requireRunning(shareId);
  }

  /**
   * Reports a shared loadout to the administrators.
   *
   * @param request the code and an optional sentence
   * @param userId the caller, from the token
   */
  @PostMapping("/reports")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(
      summary = "Report a shared loadout to the administrators.",
      description =
          "Costs one token of the budget for lookups and one report of the hour's. The owner never"
              + " learns of it.")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "The report is stored."),
    @ApiResponse(responseCode = "400", description = "LOADOUT_REPORT_TEXT_NOT_ALLOWED."),
    @ApiResponse(responseCode = "404", description = "The code opens no loadout."),
    @ApiResponse(
        responseCode = "409",
        description = "LOADOUT_SHARE_ALREADY_REPORTED: the caller's report is still open."),
    @ApiResponse(
        responseCode = "429",
        description = "A budget is spent; Retry-After says when it is back.")
  })
  public void reportSharedLoadout(
      @Valid @RequestBody LoadoutShareReportRequest request, @CurrentUserId UUID userId) {
    reports.report(userId, request);
  }

  /**
   * Lists the caller's ships a shared loadout of a type fits.
   *
   * @param shipTypeId the ship type of the share
   * @param userId the caller, from the token
   * @return the caller's ships of the type, loaners included
   */
  @GetMapping("/ships")
  @Operation(summary = "List the caller's ships of a type to take a shared loadout over onto.")
  @ApiResponse(responseCode = "200", description = "The ships by name, empty without one.")
  public List<TakeOverShipDto> listTakeOverShips(
      @RequestParam UUID shipTypeId, @CurrentUserId UUID userId) {
    return takeOver.ships(userId, shipTypeId);
  }

  /**
   * Takes a shared loadout over as an own one.
   *
   * @param request the code, the caller's ship and the name
   * @param userId the caller, from the token
   * @return the new loadout
   */
  @PostMapping("/take-over")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(
      summary = "Copy a shared loadout onto one of the caller's ships.",
      description =
          "All of it or nothing. Costs one token of the budget for lookups. A taken name gets a"
              + " number.")
  @ApiResponses({
    @ApiResponse(responseCode = "201", description = "The new loadout, not active."),
    @ApiResponse(
        responseCode = "404",
        description = "The code opens no loadout, or the caller has no such ship."),
    @ApiResponse(
        responseCode = "409",
        description =
            "LOADOUT_SHARE_OF_OTHER_SHIP_TYPE, LOADOUT_SHARE_STALE, LOADOUT_LIMIT_REACHED,"
                + " LOADOUT_SHIP_TYPE_CARRIES_NONE, or the owner saved it at the same moment."),
    @ApiResponse(
        responseCode = "429",
        description = "The budget is spent; Retry-After says when it is back.")
  })
  public LoadoutDto takeOverSharedLoadout(
      @Valid @RequestBody LoadoutTakeOverRequest request, @CurrentUserId UUID userId) {
    return takeOver.takeOver(userId, request);
  }
}
