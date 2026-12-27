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
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLoadoutNoteService;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLoadoutReader;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLoadoutWriteService;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeResolvedLoadoutService;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeChangeResultDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutChangeSet;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutNoteChangeSet;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutNoteListDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutNotesChange;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutPageDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeResolvedLoadoutDto;
import de.greluc.krt.profit.basetool.backend.loadout.api.MemberLoadoutReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.NotesAccess;
import de.greluc.krt.profit.basetool.backend.platform.api.SubjectAuthentication;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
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
  private final ExchangeResolvedLoadoutService resolvedService;
  private final ExchangeLoadoutWriteService writeService;
  private final ExchangeLoadoutNoteService noteService;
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

  /**
   * Returns one loadout with the part that counts on every slot.
   *
   * @param id the loadout
   * @param authentication the relayed acting member the gate admitted
   * @return the resolved loadout
   */
  @NotNull
  @GetMapping("/{id}/resolved")
  @PreAuthorize("@exchangeGate.allows('exchange.loadouts.read', authentication)")
  @Operation(
      summary = "Exchange: one of my loadouts, resolved",
      description =
          "Gateway-only. Every slot with the part that counts, a factory part that stands in with"
              + " its reason, and the weapon groups. No computed value.")
  @ApiResponse(responseCode = "200", description = "The resolved loadout")
  @ApiResponse(responseCode = "404", description = "Unknown or another member's (NOT_FOUND)")
  @ApiResponse(
      responseCode = "409",
      description = "The ship's type carries no loadouts at present (LOADOUT_DORMANT)")
  public ResponseEntity<ExchangeResolvedLoadoutDto> resolvedLoadout(
      @NotNull @PathVariable UUID id, @NotNull Authentication authentication) {
    return ResponseEntity.ok(
        resolvedService.read(ExchangeCaller.of((SubjectAuthentication) authentication), id));
  }

  /**
   * Applies a change set to the member's loadouts.
   *
   * @param changeSet the links, creates, changes and deletes
   * @param authentication the relayed acting member the gate admitted
   * @return the result
   */
  @NotNull
  @PostMapping("/changes")
  @PreAuthorize("@exchangeGate.allows('exchange.loadouts.write', authentication)")
  @Operation(
      summary = "Exchange: change my loadouts",
      description = "Gateway-only. 409 MASS_CHANGE_CONFIRMATION_REQUIRED writes nothing.")
  @ApiResponse(responseCode = "200", description = "The result")
  @ApiResponse(
      responseCode = "400",
      description = "An op lacks a field, names a slot twice, or the set is too large")
  @ApiResponse(
      responseCode = "409",
      description =
          "The member must confirm the batch (MASS_CHANGE_CONFIRMATION_REQUIRED), or another change"
              + " locks the member's ships or loaners and nothing was written"
              + " (HANGAR_LOANERS_BUSY)")
  public ResponseEntity<ExchangeChangeResultDto> loadoutChanges(
      @NotNull @Valid @RequestBody ExchangeLoadoutChangeSet changeSet,
      @NotNull Authentication authentication) {
    return ResponseEntity.ok(
        writeService.apply(ExchangeCaller.of((SubjectAuthentication) authentication), changeSet));
  }

  /**
   * Returns the private notes of one loadout.
   *
   * @param id the loadout
   * @param authentication the relayed acting member the gate admitted
   * @return its notes
   */
  @NotNull
  @GetMapping("/{id}/notes")
  @PreAuthorize("@exchangeGate.allows('exchange.loadouts.notes', authentication)")
  @Operation(
      summary = "Exchange: the notes of one of my loadouts",
      description = "Gateway-only. Notes whose slot is gone are included.")
  @ApiResponse(responseCode = "200", description = "The notes")
  @ApiResponse(responseCode = "404", description = "Unknown or another member's (NOT_FOUND)")
  public ResponseEntity<ExchangeLoadoutNoteListDto> loadoutNotes(
      @NotNull @PathVariable UUID id, @NotNull Authentication authentication) {
    return ResponseEntity.ok(
        noteService.read(ExchangeCaller.of((SubjectAuthentication) authentication), id));
  }

  /**
   * Applies a change set to the private notes of one loadout.
   *
   * @param id the loadout
   * @param changeSet the writes and deletes
   * @param authentication the relayed acting member the gate admitted
   * @return the result
   */
  @NotNull
  @PostMapping("/{id}/notes/changes")
  @PreAuthorize("@exchangeGate.allows('exchange.loadouts.notes', authentication)")
  @Operation(
      summary = "Exchange: change the notes of one of my loadouts",
      description = "Gateway-only. 409 MASS_CHANGE_CONFIRMATION_REQUIRED writes nothing.")
  @ApiResponse(responseCode = "200", description = "The result")
  @ApiResponse(responseCode = "400", description = "An op lacks a field")
  @ApiResponse(responseCode = "404", description = "Unknown or another member's (NOT_FOUND)")
  @ApiResponse(
      responseCode = "409",
      description =
          "The member must confirm the batch (MASS_CHANGE_CONFIRMATION_REQUIRED), or another change"
              + " locks the member's ships or loaners and nothing was written"
              + " (HANGAR_LOANERS_BUSY)")
  public ResponseEntity<ExchangeChangeResultDto> loadoutNoteChanges(
      @NotNull @PathVariable UUID id,
      @NotNull @Valid @RequestBody ExchangeLoadoutNoteChangeSet changeSet,
      @NotNull Authentication authentication) {
    return ResponseEntity.ok(
        noteService.apply(
            ExchangeCaller.of((SubjectAuthentication) authentication),
            new ExchangeLoadoutNotesChange(id, changeSet.ops(), changeSet.dryRun())));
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
