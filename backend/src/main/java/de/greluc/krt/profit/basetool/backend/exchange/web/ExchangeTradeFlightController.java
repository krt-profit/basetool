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
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeTradeFlightService;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeFlightDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeFlightHistoryDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeFlightWriteDto.ExchangeTradeFlightCounterDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeFlightWriteDto.ExchangeTradeFlightEntryDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeFlightWriteDto.ExchangeTradeFlightMarksDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeFlightWriteDto.ExchangeTradeFlightPositionDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeFlightWriteDto.ExchangeTradeFlightStartDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeFlightWriteDto.ExchangeTradeFlightTickDto;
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

/** The member's personal trade-route flight of an exchange client (REQ-TXCH-018). */
@RestController
@RequestMapping("/api/v1/exchange/trade-routes/flight")
@RequiredArgsConstructor
@Tag(name = "Exchange — trade routes", description = "Trade routes for the member's clients")
public class ExchangeTradeFlightController {

  private static final String FLY =
      "@exchangeGate.allows('exchange.traderoutes.fly', authentication)";

  private final ExchangeTradeFlightService flights;

  /**
   * Reads the running flight.
   *
   * @param authentication the acting member and client
   * @return the flight
   */
  @NotNull
  @GetMapping
  @PreAuthorize(FLY)
  @Operation(
      summary = "Exchange: read the trade route I fly",
      description = "Gateway-only. The route, its loading jobs and how each ship stands.")
  @ApiResponse(responseCode = "200", description = "The flight")
  @ApiResponse(
      responseCode = "403",
      description = "A loadout or hangar ship the client may not read counts in it")
  @ApiResponse(responseCode = "404", description = "The member flies no route")
  public ResponseEntity<ExchangeTradeFlightDto> read(@NotNull Authentication authentication) {
    return ResponseEntity.ok(flights.read(caller(authentication), authentication));
  }

  /**
   * Lists the ended flights.
   *
   * @param authentication the acting member and client
   * @return the flights, the last ended first
   */
  @NotNull
  @GetMapping("/history")
  @PreAuthorize(FLY)
  @Operation(
      summary = "Exchange: list the trade routes I flew",
      description =
          "Gateway-only. A flight with a loadout or hangar ship the client may not read comes"
              + " without figures.")
  @ApiResponse(responseCode = "200", description = "The flights, the last ended first")
  public ResponseEntity<ExchangeTradeFlightHistoryDto> history(
      @NotNull Authentication authentication) {
    return ResponseEntity.ok(flights.history(caller(authentication), authentication));
  }

  /**
   * Starts a flight on a route a job of the client found.
   *
   * @param body the job's route
   * @param authentication the acting member and client
   * @return {@code 201} with the flight
   */
  @NotNull
  @PostMapping
  @PreAuthorize(FLY)
  @Operation(
      summary = "Exchange: start flying a computed trade route",
      description =
          "Gateway-only. A running flight is never replaced; a repeated startId answers its"
              + " flight.")
  @ApiResponse(responseCode = "201", description = "The flight")
  @ApiResponse(
      responseCode = "403",
      description = "A loadout or hangar ship the client may not read counts in it")
  @ApiResponse(responseCode = "404", description = "No such job, or it expired")
  @ApiResponse(
      responseCode = "409",
      description =
          "No route of the job, another flight runs, or the flight with that startId has ended")
  public ResponseEntity<ExchangeTradeFlightDto> start(
      @NotNull @Valid @RequestBody ExchangeTradeFlightStartDto body,
      @NotNull Authentication authentication) {
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(flights.start(caller(authentication), body, authentication));
  }

  /**
   * Moves the convoy one step.
   *
   * @param body the step
   * @param authentication the acting member and client
   * @return the flight
   */
  @NotNull
  @PostMapping("/position")
  @PreAuthorize(FLY)
  @Operation(
      summary = "Exchange: move along the flown trade route",
      description = "Gateway-only. A step already taken changes nothing.")
  @ApiResponse(responseCode = "200", description = "The flight after the change")
  @ApiResponse(
      responseCode = "403",
      description = "A loadout or hangar ship the client may not read counts in it")
  @ApiResponse(responseCode = "404", description = "The member flies no such route")
  @ApiResponse(responseCode = "409", description = "A stale counter")
  public ResponseEntity<ExchangeTradeFlightDto> step(
      @NotNull @Valid @RequestBody ExchangeTradeFlightPositionDto body,
      @NotNull Authentication authentication) {
    return ResponseEntity.ok(flights.step(caller(authentication), body, authentication));
  }

  /**
   * Ticks or unticks a loading job.
   *
   * @param id the loading job
   * @param body what was traded
   * @param authentication the acting member and client
   * @return the flight with the difference a re-plan made
   */
  @NotNull
  @PostMapping("/loading-jobs/{id}")
  @PreAuthorize(FLY)
  @Operation(
      summary = "Exchange: tick a loading job of the flown trade route",
      description = "Gateway-only. What differs from the plan plans the rest anew.")
  @ApiResponse(responseCode = "200", description = "The flight after the change")
  @ApiResponse(responseCode = "400", description = "The ship cannot trade that much")
  @ApiResponse(
      responseCode = "403",
      description = "A loadout or hangar ship the client may not read counts in it")
  @ApiResponse(responseCode = "404", description = "The member flies no such route")
  @ApiResponse(responseCode = "409", description = "A stale counter")
  public ResponseEntity<ExchangeTradeFlightDto> tick(
      @NotNull @PathVariable UUID id,
      @NotNull @Valid @RequestBody ExchangeTradeFlightTickDto body,
      @NotNull Authentication authentication) {
    return ResponseEntity.ok(flights.tick(caller(authentication), id, body, authentication));
  }

  /**
   * Replaces every mark of the flight.
   *
   * @param body the marks
   * @param authentication the acting member and client
   * @return the flight
   */
  @NotNull
  @PostMapping("/marks")
  @PreAuthorize(FLY)
  @Operation(
      summary = "Exchange: mark stops of the flown trade route",
      description = "Gateway-only. Replaces every mark together.")
  @ApiResponse(responseCode = "200", description = "The flight after the change")
  @ApiResponse(
      responseCode = "403",
      description = "A loadout or hangar ship the client may not read counts in it")
  @ApiResponse(responseCode = "404", description = "The member flies no such route")
  @ApiResponse(responseCode = "409", description = "A stale counter")
  public ResponseEntity<ExchangeTradeFlightDto> mark(
      @NotNull @Valid @RequestBody ExchangeTradeFlightMarksDto body,
      @NotNull Authentication authentication) {
    return ResponseEntity.ok(flights.mark(caller(authentication), body, authentication));
  }

  /**
   * Takes back the last edit since the last tick.
   *
   * @param body the flight and its route counter
   * @param authentication the acting member and client
   * @return the flight
   */
  @NotNull
  @PostMapping("/undo")
  @PreAuthorize(FLY)
  @Operation(
      summary = "Exchange: undo an edit of the flown trade route",
      description = "Gateway-only. Without an edit it changes nothing.")
  @ApiResponse(responseCode = "200", description = "The flight after the change")
  @ApiResponse(
      responseCode = "403",
      description = "A loadout or hangar ship the client may not read counts in it")
  @ApiResponse(responseCode = "404", description = "The member flies no such route")
  @ApiResponse(responseCode = "409", description = "A stale counter")
  public ResponseEntity<ExchangeTradeFlightDto> undo(
      @NotNull @Valid @RequestBody ExchangeTradeFlightCounterDto body,
      @NotNull Authentication authentication) {
    return ResponseEntity.ok(flights.undo(caller(authentication), body, authentication));
  }

  /**
   * Repeats the last edit that was taken back.
   *
   * @param body the flight and its route counter
   * @param authentication the acting member and client
   * @return the flight
   */
  @NotNull
  @PostMapping("/redo")
  @PreAuthorize(FLY)
  @Operation(
      summary = "Exchange: repeat an edit of the flown trade route",
      description = "Gateway-only. Without an undone edit it changes nothing.")
  @ApiResponse(responseCode = "200", description = "The flight after the change")
  @ApiResponse(
      responseCode = "403",
      description = "A loadout or hangar ship the client may not read counts in it")
  @ApiResponse(responseCode = "404", description = "The member flies no such route")
  @ApiResponse(responseCode = "409", description = "A stale counter")
  public ResponseEntity<ExchangeTradeFlightDto> redo(
      @NotNull @Valid @RequestBody ExchangeTradeFlightCounterDto body,
      @NotNull Authentication authentication) {
    return ResponseEntity.ok(flights.redo(caller(authentication), body, authentication));
  }

  /**
   * Completes the flight at its last stop.
   *
   * @param body the flight and its route counter
   * @param authentication the acting member and client
   * @return the entry of the history
   */
  @NotNull
  @PostMapping("/finish")
  @PreAuthorize(FLY)
  @Operation(
      summary = "Exchange: finish the flown trade route",
      description = "Gateway-only. The convoy has to be at the last stop.")
  @ApiResponse(responseCode = "200", description = "The entry of the history")
  @ApiResponse(
      responseCode = "403",
      description = "A loadout or hangar ship the client may not read counts in it")
  @ApiResponse(responseCode = "404", description = "The member flies no such route")
  @ApiResponse(responseCode = "409", description = "A stale counter")
  public ResponseEntity<ExchangeTradeFlightEntryDto> finish(
      @NotNull @Valid @RequestBody ExchangeTradeFlightCounterDto body,
      @NotNull Authentication authentication) {
    return ResponseEntity.ok(flights.finish(caller(authentication), body, authentication));
  }

  /**
   * Gives the flight up.
   *
   * @param body the flight and its route counter
   * @param authentication the acting member and client
   * @return the entry of the history
   */
  @NotNull
  @PostMapping("/abandon")
  @PreAuthorize(FLY)
  @Operation(
      summary = "Exchange: abandon the flown trade route",
      description = "Gateway-only. It stays in the history.")
  @ApiResponse(responseCode = "200", description = "The entry of the history")
  @ApiResponse(
      responseCode = "403",
      description = "A loadout or hangar ship the client may not read counts in it")
  @ApiResponse(responseCode = "404", description = "The member flies no such route")
  @ApiResponse(responseCode = "409", description = "A stale counter")
  public ResponseEntity<ExchangeTradeFlightEntryDto> abandon(
      @NotNull @Valid @RequestBody ExchangeTradeFlightCounterDto body,
      @NotNull Authentication authentication) {
    return ResponseEntity.ok(flights.abandon(caller(authentication), body, authentication));
  }

  /**
   * Deletes an ended flight for good.
   *
   * @param id the entry of the history
   * @param authentication the acting member and client
   * @return the id it had
   */
  @NotNull
  @PostMapping("/history/{id}/delete")
  @PreAuthorize(FLY)
  @Operation(
      summary = "Exchange: delete an ended flight",
      description = "Gateway-only. It cannot be undone.")
  @ApiResponse(responseCode = "200", description = "The id it had")
  @ApiResponse(
      responseCode = "403",
      description = "A loadout or hangar ship the client may not read counts in it")
  @ApiResponse(responseCode = "404", description = "Unknown or foreign entry")
  public ResponseEntity<ExchangeTradeFlightEntryDto> deleteEnded(
      @NotNull @PathVariable UUID id, @NotNull Authentication authentication) {
    return ResponseEntity.ok(flights.deleteEnded(caller(authentication), id, authentication));
  }

  @NotNull
  private static ExchangeCaller caller(@NotNull Authentication authentication) {
    return ExchangeCaller.of((SubjectAuthentication) authentication);
  }
}
