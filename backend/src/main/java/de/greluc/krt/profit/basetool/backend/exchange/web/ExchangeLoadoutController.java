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
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeCapability;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeGate;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLoadoutFeedService;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLoadoutReader;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutPageDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.MemberLoadoutReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesAccess;
import de.greluc.krt.profit.basetool.backend.platform.api.SubjectAuthentication;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The member's loadouts for an exchange client, reachable only from the ingest gateway
 * (REQ-LXCH-001).
 */
@RestController
@RequestMapping("/api/v1/exchange/me/loadouts")
@RequiredArgsConstructor
@Tag(name = "Exchange — loadouts", description = "The member's loadouts and their changes")
public class ExchangeLoadoutController {

  private final ExchangeLoadoutFeedService feedService;
  private final ExchangeGate gate;

  /**
   * Returns a snapshot page, or with {@code cursor} the changes since it.
   *
   * @param cursor the cursor of the last page, or absent for a new snapshot
   * @param limit the page size, at most 100
   * @param authentication the relayed acting member the gate admitted
   * @return the snapshot or feed page of the member's loadouts
   */
  @NotNull
  @GetMapping
  @PreAuthorize("@exchangeGate.allows('exchange.loadouts.read', authentication)")
  @Operation(
      summary = "Exchange: my loadouts and their changes",
      description =
          "Gateway-only. Without a cursor a snapshot, with one the changes since it. The mark of"
              + " the notes and the share code need capabilities of their own.")
  @ApiResponse(responseCode = "200", description = "The page")
  @ApiResponse(responseCode = "410", description = "The cursor has expired (CURSOR_EXPIRED)")
  public ResponseEntity<ExchangeLoadoutPageDto> loadouts(
      @Nullable @RequestParam(required = false) String cursor,
      @RequestParam(defaultValue = "" + MemberLoadoutReader.MAX_LOADOUTS) int limit,
      @NotNull Authentication authentication) {
    return ResponseEntity.ok(feedService.page(reader(authentication), cursor, limit));
  }

  private @NotNull ExchangeLoadoutReader reader(@NotNull Authentication authentication) {
    return new ExchangeLoadoutReader(
        ExchangeCaller.of((SubjectAuthentication) authentication),
        gate.holds(ExchangeCapability.LOADOUTS_NOTES, authentication)
            ? NotesAccess.GRANTED
            : NotesAccess.WITHHELD,
        gate.holds(ExchangeCapability.LOADOUTS_SHARE, authentication));
  }
}
