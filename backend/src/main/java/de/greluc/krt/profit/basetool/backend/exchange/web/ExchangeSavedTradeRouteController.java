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

package de.greluc.krt.profit.basetool.backend.exchange.web;

import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeCaller;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeSavedTradeRouteService;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteListDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteWriteDto.ExchangeSavedTradeRouteContentDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteWriteDto.ExchangeSavedTradeRouteCreateDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteWriteDto.ExchangeSavedTradeRouteDeleteDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteWriteDto.ExchangeSavedTradeRouteDeletedDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteWriteDto.ExchangeSavedTradeRouteLabelDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteWriteDto.ExchangeSavedTradeRouteWrittenDto;
import de.greluc.krt.profit.basetool.backend.platform.api.SubjectAuthentication;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The member's saved trade routes of an exchange client (REQ-TXCH-017). */
@RestController
@RequestMapping("/api/v1/exchange/trade-routes/saved-routes")
@RequiredArgsConstructor
@Tag(name = "Exchange — trade routes", description = "Trade routes for the member's clients")
public class ExchangeSavedTradeRouteController {

  private final ExchangeSavedTradeRouteService routes;

  /**
   * Lists the member's saved routes.
   *
   * @param authentication the acting member and client
   * @return the routes, last opened first
   */
  @NotNull
  @GetMapping
  @PreAuthorize("@exchangeGate.allows('exchange.traderoutes.read', authentication)")
  @Operation(
      summary = "Exchange: list my saved trade routes",
      description =
          "Gateway-only. A route with a loadout or hangar ship the client may not read comes"
              + " without figures.")
  @ApiResponse(responseCode = "200", description = "The routes, last opened first")
  public ResponseEntity<ExchangeSavedTradeRouteListDto> list(
      @NotNull Authentication authentication) {
    return ResponseEntity.ok(routes.list(caller(authentication), authentication));
  }

  /**
   * Reads a saved route.
   *
   * @param id the route
   * @param authentication the acting member and client
   * @return the route with its content
   */
  @NotNull
  @GetMapping("/{id}")
  @PreAuthorize("@exchangeGate.allows('exchange.traderoutes.read', authentication)")
  @Operation(
      summary = "Exchange: read one of my saved trade routes",
      description = "Gateway-only. The request it was computed for and its last snapshot.")
  @ApiResponse(responseCode = "200", description = "The route")
  @ApiResponse(
      responseCode = "403",
      description = "A loadout or hangar ship the client may not read counts in it")
  @ApiResponse(responseCode = "404", description = "Unknown or foreign route")
  public ResponseEntity<ExchangeSavedTradeRouteDto> read(
      @NotNull @PathVariable UUID id, @NotNull Authentication authentication) {
    return ResponseEntity.ok(routes.read(caller(authentication), id, authentication));
  }

  /**
   * Saves a route a job of the client found.
   *
   * @param body the job's route and the label
   * @param authentication the acting member and client
   * @return {@code 201} with the route's id and counters
   */
  @NotNull
  @PostMapping
  @PreAuthorize("@exchangeGate.allows('exchange.traderoutes.write', authentication)")
  @Operation(
      summary = "Exchange: save a computed trade route",
      description = "Gateway-only. The server takes request, stops and snapshot from the job.")
  @ApiResponse(responseCode = "201", description = "The saved route")
  @ApiResponse(
      responseCode = "403",
      description = "A loadout or hangar ship the client may not read counts in the job")
  @ApiResponse(responseCode = "404", description = "No such job, or it expired")
  @ApiResponse(responseCode = "409", description = "No route of the job, or 50 routes saved")
  public ResponseEntity<ExchangeSavedTradeRouteWrittenDto> save(
      @NotNull @Valid @RequestBody ExchangeSavedTradeRouteCreateDto body,
      @NotNull Authentication authentication) {
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(routes.save(caller(authentication), body, authentication));
  }

  /**
   * Replaces the name and the note of a saved route.
   *
   * @param id the route
   * @param body the label and the counter it is based on
   * @param authentication the acting member and client
   * @return the route's id and counters
   */
  @NotNull
  @PostMapping("/{id}/label")
  @PreAuthorize("@exchangeGate.allows('exchange.traderoutes.write', authentication)")
  @Operation(
      summary = "Exchange: rename one of my saved trade routes",
      description = "Gateway-only. Replaces name and note together.")
  @ApiResponse(responseCode = "200", description = "The route after the change")
  @ApiResponse(
      responseCode = "403",
      description = "A loadout or hangar ship the client may not read counts in it")
  @ApiResponse(responseCode = "404", description = "Unknown or foreign route")
  @ApiResponse(responseCode = "409", description = "A stale counter")
  public ResponseEntity<ExchangeSavedTradeRouteWrittenDto> changeLabel(
      @NotNull @PathVariable UUID id,
      @NotNull @Valid @RequestBody ExchangeSavedTradeRouteLabelDto body,
      @NotNull Authentication authentication) {
    return ResponseEntity.ok(routes.changeLabel(caller(authentication), id, body, authentication));
  }

  /**
   * Replaces the content of a saved route by a route a job of the client found.
   *
   * @param id the route
   * @param body the job's route and the counter the change is based on
   * @param authentication the acting member and client
   * @return the route's id and counters
   */
  @NotNull
  @PostMapping("/{id}/content")
  @PreAuthorize("@exchangeGate.allows('exchange.traderoutes.write', authentication)")
  @Operation(
      summary = "Exchange: replace the content of one of my saved trade routes",
      description = "Gateway-only. The server takes request, stops and snapshot from the job.")
  @ApiResponse(responseCode = "200", description = "The route after the change")
  @ApiResponse(
      responseCode = "403",
      description = "A loadout or hangar ship the client may not read counts in it")
  @ApiResponse(responseCode = "404", description = "Unknown or foreign route, or an expired job")
  @ApiResponse(responseCode = "409", description = "No route of the job, or a stale counter")
  public ResponseEntity<ExchangeSavedTradeRouteWrittenDto> replaceContent(
      @NotNull @PathVariable UUID id,
      @NotNull @Valid @RequestBody ExchangeSavedTradeRouteContentDto body,
      @NotNull Authentication authentication) {
    return ResponseEntity.ok(
        routes.replaceContent(caller(authentication), id, body, authentication));
  }

  /**
   * Deletes a saved route for good.
   *
   * @param id the route
   * @param body the counter the client last read
   * @param authentication the acting member and client
   * @return the id it had
   */
  @NotNull
  @PostMapping("/{id}/delete")
  @PreAuthorize("@exchangeGate.allows('exchange.traderoutes.write', authentication)")
  @Operation(
      summary = "Exchange: delete one of my saved trade routes",
      description = "Gateway-only. There is no undo.")
  @ApiResponse(responseCode = "200", description = "The route is gone")
  @ApiResponse(
      responseCode = "403",
      description = "A loadout or hangar ship the client may not read counts in it")
  @ApiResponse(responseCode = "404", description = "Unknown or foreign route")
  @ApiResponse(responseCode = "409", description = "A stale counter")
  public ResponseEntity<ExchangeSavedTradeRouteDeletedDto> delete(
      @NotNull @PathVariable UUID id,
      @NotNull @Valid @RequestBody ExchangeSavedTradeRouteDeleteDto body,
      @NotNull Authentication authentication) {
    return ResponseEntity.ok(
        routes.delete(caller(authentication), id, body.contentVersion(), authentication));
  }

  @NotNull
  private static ExchangeCaller caller(@NotNull Authentication authentication) {
    return ExchangeCaller.of((SubjectAuthentication) authentication);
  }
}
