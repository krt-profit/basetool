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
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLoadoutShareService;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutShareDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutTakeOverRequest;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeOpenedShareDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeShareCodeRequest;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTakenOverLoadoutDto;
import de.greluc.krt.profit.basetool.backend.platform.api.ActingMemberHeader;
import de.greluc.krt.profit.basetool.backend.platform.api.SubjectAuthentication;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Sharing by code for an exchange client, reachable only from the ingest gateway (REQ-LXCH-009). A
 * code travels in a body only, never in a path.
 */
@RestController
@RequestMapping("/api/v1/exchange")
@RequiredArgsConstructor
@Tag(name = "Exchange — sharing", description = "Shares of loadouts by code")
public class ExchangeLoadoutShareController {

  private final ExchangeLoadoutShareService service;

  /**
   * Shares one of the member's loadouts.
   *
   * @param id the loadout
   * @param authentication the relayed acting member the gate admitted
   * @return the running share, the same one when it was shared already
   */
  @NotNull
  @PostMapping("/me/loadouts/{id}/share")
  @PreAuthorize("@exchangeGate.allows('exchange.loadouts.share', authentication)")
  @Operation(
      summary = "Exchange: share one of my loadouts",
      description = "Gateway-only. A shared loadout keeps its code.")
  @ApiResponse(responseCode = "200", description = "The running share")
  @ApiResponse(responseCode = "404", description = "Unknown or another member's (NOT_FOUND)")
  @ApiResponse(
      responseCode = "409",
      description =
          "The member may not share (SHARING_BANNED), or the loadout is dormant"
              + " (LOADOUT_DORMANT)")
  public ResponseEntity<ExchangeLoadoutShareDto> shareLoadout(
      @NotNull @PathVariable UUID id, @NotNull Authentication authentication) {
    return ResponseEntity.ok(service.share(caller(authentication), id));
  }

  /**
   * Ends the share of one of the member's loadouts.
   *
   * @param id the loadout
   * @param authentication the relayed acting member the gate admitted
   * @return the loadout without a share code
   */
  @NotNull
  @PostMapping("/me/loadouts/{id}/share/end")
  @PreAuthorize("@exchangeGate.allows('exchange.loadouts.share', authentication)")
  @Operation(
      summary = "Exchange: end the share of one of my loadouts",
      description = "Gateway-only. Without a share nothing happens.")
  @ApiResponse(responseCode = "200", description = "The loadout, no longer shared")
  @ApiResponse(responseCode = "404", description = "Unknown or another member's (NOT_FOUND)")
  public ResponseEntity<ExchangeLoadoutShareDto> endLoadoutShare(
      @NotNull @PathVariable UUID id, @NotNull Authentication authentication) {
    return ResponseEntity.ok(service.end(caller(authentication), id));
  }

  /**
   * Opens a share code of any kind.
   *
   * @param request the code
   * @param authentication the relayed acting member the gate admitted
   * @return what the code opens
   */
  @NotNull
  @PostMapping("/share-codes/open")
  @PreAuthorize(
      "@exchangeGate.allowsEither('exchange.loadouts.read', 'exchange.traderoutes.plan',"
          + " authentication)")
  @Operation(
      summary = "Exchange: open a share code",
      description =
          "Gateway-only. Costs one lookup of the member's budget. Only a loadout comes with its"
              + " content, and only for a client that may read loadouts.")
  @ApiResponse(responseCode = "200", description = "What the code opens")
  @ApiResponse(responseCode = "404", description = "The code opens nothing (SHARE_NOT_FOUND)")
  @ApiResponse(responseCode = "429", description = "The budget is spent (RATE_LIMIT_EXCEEDED)")
  public ResponseEntity<ExchangeOpenedShareDto> openShareCode(
      @NotNull @Valid @RequestBody ExchangeShareCodeRequest request,
      @NotNull Authentication authentication) {
    return ResponseEntity.ok(
        service.open(
            caller(authentication),
            Objects.requireNonNullElse(request.code(), ""),
            authentication));
  }

  /**
   * Takes a shared loadout over as an own one.
   *
   * @param request the code, the ship and the name
   * @param idempotencyKey the client's key of the take-over as the gateway relayed it
   * @param authentication the relayed acting member the gate admitted
   * @return the new loadout, or the one an earlier take-over under the key created
   */
  @NotNull
  @PostMapping("/me/loadouts/take-over")
  @PreAuthorize("@exchangeGate.allows('exchange.loadouts.write', authentication)")
  @Operation(
      summary = "Exchange: copy a shared loadout onto one of my ships",
      description =
          "Gateway-only. All of it or nothing. Costs one lookup of the member's budget. A take-over"
              + " under an idempotency key the client already took a loadout of the member over"
              + " under answers that copy as it is, while it exists.")
  @ApiResponse(
      responseCode = "200",
      description = "The new loadout, not active, or the earlier one")
  @ApiResponse(responseCode = "400", description = "Not exactly one ship, or NAME_NOT_ALLOWED")
  @ApiResponse(
      responseCode = "404",
      description =
          "The code opens no loadout (SHARE_NOT_FOUND), or the member has no such ship"
              + " (NOT_FOUND)")
  @ApiResponse(
      responseCode = "409",
      description =
          "SHIP_TYPE_MISMATCH, SHARE_NOT_COPYABLE, LOADOUT_LIMIT, LOADOUT_DORMANT, the owner saved"
              + " it at the same moment, or HANGAR_LOANERS_BUSY")
  @ApiResponse(responseCode = "429", description = "The budget is spent (RATE_LIMIT_EXCEEDED)")
  public ResponseEntity<ExchangeTakenOverLoadoutDto> takeOverLoadout(
      @NotNull @Valid @RequestBody ExchangeLoadoutTakeOverRequest request,
      @NotNull
          @Pattern(regexp = ActingMemberHeader.EXCHANGE_IDEMPOTENCY_KEY_PATTERN)
          @RequestHeader(ActingMemberHeader.EXCHANGE_IDEMPOTENCY_KEY_HEADER)
          String idempotencyKey,
      @NotNull Authentication authentication) {
    return ResponseEntity.ok(service.takeOver(caller(authentication), request, idempotencyKey));
  }

  private static @NotNull ExchangeCaller caller(@NotNull Authentication authentication) {
    return ExchangeCaller.of((SubjectAuthentication) authentication);
  }
}
