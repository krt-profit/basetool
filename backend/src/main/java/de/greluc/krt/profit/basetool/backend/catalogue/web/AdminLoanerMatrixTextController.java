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

package de.greluc.krt.profit.basetool.backend.catalogue.web;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixTextDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixTextReads;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerMatrixTextsDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerShipTypeOptionDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerTextConfirmationResultDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerTextKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner.LoanerTextMappings;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin-only surface of the texts of the loaner matrix: every text with its mapping, the type
 * picker's ship types, and the mapping writes (REQ-HANGAR-027…029).
 */
@RestController
@RequestMapping("/api/v1/catalog/admin/loaner-matrix")
@RequiredArgsConstructor
@PreAuthorize(Roles.HAS_ROLE_ADMIN)
public class AdminLoanerMatrixTextController {

  private final LoanerMatrixTextReads reads;
  private final LoanerTextMappings mappings;

  /**
   * Returns every text with its mapping, proposal and state, and the counts per state.
   *
   * @return the tab „Texte"
   */
  @Operation(
      summary = "Read the loaner matrix texts",
      description =
          "Admin-only. Returns every distinct ship and loaner text of the kept revisions with its"
              + " own version, the ship types it maps to, its state (OPEN, CONFIRMED, IGNORED,"
              + " RESTING), the proposal of an open text and the counts per state.")
  @ApiResponses({@ApiResponse(responseCode = "200", description = "Texts returned")})
  @GetMapping("/texts")
  public @NotNull LoanerMatrixTextsDto loanerTexts() {
    return reads.texts();
  }

  /**
   * Lists the ship types the type picker offers a text of a kind.
   *
   * @param kind the cell the text comes from
   * @param query the part of the name typed, or {@code null} for any
   * @return the matching ship types by name
   */
  @Operation(
      summary = "Search the ship types a loaner matrix text may map to",
      description =
          "Admin-only. A ship text may map to any ship type, a loaner text only to a flight-ready"
              + " game type (a P4K GUID, not retired, no concept ship); hidden types are included."
              + " At most "
              + LoanerMatrixTextReads.MAX_OPTIONS
              + " types by name.")
  @ApiResponses({@ApiResponse(responseCode = "200", description = "Ship types returned")})
  @GetMapping("/ship-types")
  public @NotNull List<LoanerShipTypeOptionDto> loanerShipTypes(
      @RequestParam @NotNull LoanerTextKind kind,
      @RequestParam(required = false) @Nullable String query) {
    return reads.shipTypeOptions(kind, query);
  }

  /**
   * Maps a text to ship types: confirms an open text, changes a confirmed one or maps an ignored
   * one; the change takes effect at once.
   *
   * @param id the text
   * @param request the ship types and the text's counter the administrator last saw
   * @return the text after the write
   */
  @Operation(
      summary = "Map a loaner matrix text",
      description =
          "Admin-only. Confirms an open text, changes a confirmed one or maps an ignored one."
              + " Each text carries a version of its own; a loaner text maps only to flight-ready"
              + " game types.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Text mapped"),
    @ApiResponse(
        responseCode = "400",
        description = "A ship type is unknown or no flight-ready game type for a loaner text"),
    @ApiResponse(responseCode = "404", description = "No text has the id"),
    @ApiResponse(responseCode = "409", description = "The text changed since it was read")
  })
  @PutMapping("/texts/{id}/mapping")
  public @NotNull LoanerMatrixTextDto mapLoanerText(
      @PathVariable @NotNull UUID id,
      @RequestBody @Valid @NotNull LoanerTextMappingRequest request) {
    return mappings.map(id, request.version(), request.shipTypeIds());
  }

  /**
   * Sets a text to ignore; it then grants nothing.
   *
   * @param id the text
   * @param request the text's counter the administrator last saw
   * @return the text after the write
   */
  @Operation(
      summary = "Ignore a loaner matrix text",
      description = "Admin-only. The text then maps to no ship type and grants nothing.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Text ignored"),
    @ApiResponse(responseCode = "404", description = "No text has the id"),
    @ApiResponse(responseCode = "409", description = "The text changed since it was read")
  })
  @PostMapping("/texts/{id}/ignore")
  public @NotNull LoanerMatrixTextDto ignoreLoanerText(
      @PathVariable @NotNull UUID id,
      @RequestBody @Valid @NotNull LoanerTextIgnoreRequest request) {
    return mappings.ignore(id, request.version());
  }

  /**
   * Confirms the selected open texts in one step, all or none.
   *
   * @param request the selected texts with their mappings and counters
   * @return how many texts were confirmed
   */
  @Operation(
      summary = "Confirm the selected loaner matrix texts",
      description =
          "Admin-only. Confirms every selected open text with its mapping, all or none. A grouped"
              + " text or one without a proposal is refused; it is confirmed on its own.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Texts confirmed"),
    @ApiResponse(
        responseCode = "400",
        description = "A text is not open, grouped, without a proposal, or maps against the rules"),
    @ApiResponse(responseCode = "404", description = "A text is gone"),
    @ApiResponse(responseCode = "409", description = "A text changed since it was read")
  })
  @PostMapping("/texts/confirm")
  public @NotNull LoanerTextConfirmationResultDto confirmLoanerTexts(
      @RequestBody @Valid @NotNull LoanerTextConfirmationRequest request) {
    return new LoanerTextConfirmationResultDto(mappings.confirmSelected(request.texts()));
  }
}
