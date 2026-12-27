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

import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.platform.api.CurrentUserId;
import de.greluc.krt.profit.basetool.backend.traderoute.api.OwnStopRating;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopRatingRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.rating.StopRatingReset;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.rating.StopRatingResetResult;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.rating.StopRatingService;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.rating.StopRatings;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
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

/**
 * Takes the members' reports about stops and shows their aggregates (REQ-TRADE-115 to
 * REQ-TRADE-128). No answer names who reported.
 */
@RestController
@RequestMapping("/api/v1/trade-routes/ratings")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('KRT_MEMBER','ADMIN')")
@Tag(name = "Trade routes", description = "Trade routes over the commodity terminals.")
@SecurityRequirement(name = "bearer-jwt")
public class StopRatingsController {

  private static final int MAX_TERMINALS = 100;

  private final StopRatingService service;
  private final StopRatingReset reset;

  /**
   * Shows the aggregates of the current data version.
   *
   * @param terminalId the terminals whose availability is shown as well
   * @param memberId the caller, whose own newest reports stand beside them
   * @return the aggregates
   */
  @GetMapping
  @Operation(
      summary = "Show the danger of the places and the bugs of the terminals enough members rated.",
      description =
          "With terminalId also the availability of those terminals' commodities. The aggregates"
              + " belong to the data version and follow a report after up to about 1 h 16 min.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The aggregates."),
    @ApiResponse(responseCode = "400", description = "Validation failed."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no member."),
    @ApiResponse(responseCode = "404", description = "The route tool is switched off.")
  })
  public StopRatings showStopRatings(
      @RequestParam(defaultValue = "") @Size(max = MAX_TERMINALS) Set<UUID> terminalId,
      @CurrentUserId UUID memberId) {
    return service.show(memberId, terminalId);
  }

  /**
   * Reports what the caller observed at a stop.
   *
   * @param request the object and the value
   * @param memberId the caller
   */
  @PostMapping
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(
      summary = "Report the danger of a place, the bugs of a terminal or an availability.",
      description = "A second report on the same object on the same UTC day replaces the first.")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "The report is stored."),
    @ApiResponse(
        responseCode = "400",
        description =
            "Validation failed, TRADE_ROUTE_UNKNOWN_REFERENCE or the terminal does not trade the"
                + " commodity on that side."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no member."),
    @ApiResponse(responseCode = "404", description = "The route tool is switched off."),
    @ApiResponse(responseCode = "429", description = "The hour's reports are used up.")
  })
  public void reportStop(
      @Valid @RequestBody StopRatingRequest request, @CurrentUserId UUID memberId) {
    service.report(memberId, request);
  }

  /**
   * Lists the caller's own counting reports.
   *
   * @param memberId the caller
   * @return the reports, the newest first
   */
  @GetMapping("/mine")
  @Operation(summary = "List the caller's own reports that still count, newest first.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The reports."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no member."),
    @ApiResponse(responseCode = "404", description = "The route tool is switched off.")
  })
  public List<OwnStopRating> listOwnStopRatings(@CurrentUserId UUID memberId) {
    return service.own(memberId);
  }

  /**
   * Deletes one of the caller's reports.
   *
   * @param reportId the report
   * @param memberId the caller
   */
  @DeleteMapping("/mine/{reportId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(summary = "Delete one of the caller's own reports.")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "The report is gone."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no member."),
    @ApiResponse(responseCode = "404", description = "The tool is off or there is no such report.")
  })
  public void deleteOwnStopRating(@PathVariable UUID reportId, @CurrentUserId UUID memberId) {
    service.delete(memberId, reportId);
  }

  /**
   * Removes every report about one object.
   *
   * @param object the object
   * @return how many were removed, as far as that may be told
   */
  @PostMapping("/reset")
  @PreAuthorize(Roles.HAS_ROLE_ADMIN)
  @Operation(
      summary = "Remove every report about one object.",
      description =
          "Admins only. The aggregate is gone with the next read. The answer names the number of"
              + " reports only when enough members for an aggregate had made them.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The reports are removed."),
    @ApiResponse(responseCode = "400", description = "Validation failed."),
    @ApiResponse(responseCode = "401", description = "Authentication required."),
    @ApiResponse(responseCode = "403", description = "The caller is no admin."),
    @ApiResponse(responseCode = "404", description = "The route tool is switched off.")
  })
  public StopRatingResetResult resetStopRatings(@Valid @RequestBody RatingObject object) {
    return new StopRatingResetResult(reset.reset(object));
  }
}
