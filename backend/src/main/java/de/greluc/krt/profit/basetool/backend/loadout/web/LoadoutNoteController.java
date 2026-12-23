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

import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutNoteCreateRequest;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutNoteDto;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutNoteMoveRequest;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutNoteRequest;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutNoteService;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutNotesDto;
import de.greluc.krt.profit.basetool.backend.platform.api.CurrentUserId;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The private notes on the slots of the caller's own loadouts (REQ-LOADOUT-009). No other endpoint
 * returns a note or tells that one exists.
 */
@RestController
@RequestMapping("/api/v1/loadouts/{loadoutId}/notes")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Tag(name = "Loadouts", description = "The loadouts a member keeps for the ships of their hangar.")
@SecurityRequirement(name = "bearer-jwt")
public class LoadoutNoteController {

  private final LoadoutNoteService service;

  /**
   * Lists the notes of one of the caller's loadouts.
   *
   * @param loadoutId the loadout
   * @param userId the caller, from the token
   * @return the notes, those whose slot is gone included
   */
  @GetMapping
  @Operation(summary = "List the private notes of one of the caller's loadouts.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The notes by slot path."),
    @ApiResponse(responseCode = "404", description = "The caller has no such loadout.")
  })
  public LoadoutNotesDto listLoadoutNotes(
      @PathVariable UUID loadoutId, @CurrentUserId UUID userId) {
    return service.view(userId, loadoutId);
  }

  /**
   * Writes the first note of a slot.
   *
   * @param loadoutId the loadout
   * @param request the slot and the text
   * @param userId the caller, from the token
   * @return the stored note
   */
  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Write a private note on a slot of one of the caller's loadouts.")
  @ApiResponses({
    @ApiResponse(responseCode = "201", description = "The stored note."),
    @ApiResponse(
        responseCode = "400",
        description = "The text is refused, or LOADOUT_SLOT_NOT_SETTABLE."),
    @ApiResponse(responseCode = "404", description = "The caller has no such loadout."),
    @ApiResponse(
        responseCode = "409",
        description = "The slot has a note already, or LOADOUT_SHIP_TYPE_CARRIES_NONE.")
  })
  public LoadoutNoteDto createLoadoutNote(
      @PathVariable UUID loadoutId,
      @Valid @RequestBody LoadoutNoteCreateRequest request,
      @CurrentUserId UUID userId) {
    return service.create(userId, loadoutId, request);
  }

  /**
   * Changes the text of a note.
   *
   * @param loadoutId the loadout
   * @param noteId the note
   * @param request the text and the counter the caller last saw
   * @param userId the caller, from the token
   * @return the note after the change
   */
  @PutMapping("/{noteId}")
  @Operation(summary = "Change a private note of one of the caller's loadouts.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The note after the change."),
    @ApiResponse(responseCode = "400", description = "The text is refused."),
    @ApiResponse(responseCode = "404", description = "The caller has no such loadout or note."),
    @ApiResponse(
        responseCode = "409",
        description = "The note changed meanwhile, or LOADOUT_SHIP_TYPE_CARRIES_NONE.")
  })
  public LoadoutNoteDto changeLoadoutNote(
      @PathVariable UUID loadoutId,
      @PathVariable UUID noteId,
      @Valid @RequestBody LoadoutNoteRequest request,
      @CurrentUserId UUID userId) {
    return service.change(userId, loadoutId, noteId, request);
  }

  /**
   * Moves a note whose slot is gone to another slot.
   *
   * @param loadoutId the loadout
   * @param noteId the note
   * @param request the slot and the counter the caller last saw
   * @param userId the caller, from the token
   * @return the note on its new slot
   */
  @PutMapping("/{noteId}/slot")
  @Operation(summary = "Move a private note without a slot to a slot of the caller's loadout.")
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "The note on its new slot."),
    @ApiResponse(responseCode = "400", description = "LOADOUT_SLOT_NOT_SETTABLE."),
    @ApiResponse(responseCode = "404", description = "The caller has no such loadout or note."),
    @ApiResponse(
        responseCode = "409",
        description =
            "The note changed meanwhile, LOADOUT_NOTE_HAS_SLOT, LOADOUT_TARGET_OCCUPIED or"
                + " LOADOUT_SHIP_TYPE_CARRIES_NONE.")
  })
  public LoadoutNoteDto moveLoadoutNote(
      @PathVariable UUID loadoutId,
      @PathVariable UUID noteId,
      @Valid @RequestBody LoadoutNoteMoveRequest request,
      @CurrentUserId UUID userId) {
    return service.move(userId, loadoutId, noteId, request);
  }

  /**
   * Deletes a note.
   *
   * @param loadoutId the loadout
   * @param noteId the note
   * @param version the counter the caller last saw
   * @param userId the caller, from the token
   */
  @DeleteMapping("/{noteId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(summary = "Delete a private note of one of the caller's loadouts.")
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "The note is deleted."),
    @ApiResponse(responseCode = "404", description = "The caller has no such loadout or note."),
    @ApiResponse(
        responseCode = "409",
        description = "The note changed meanwhile, or LOADOUT_SHIP_TYPE_CARRIES_NONE.")
  })
  public void deleteLoadoutNote(
      @PathVariable UUID loadoutId,
      @PathVariable UUID noteId,
      @RequestParam long version,
      @CurrentUserId UUID userId) {
    service.delete(userId, loadoutId, noteId, version);
  }
}
