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

package de.greluc.krt.profit.basetool.frontend.loadout.web;

import static de.greluc.krt.profit.basetool.frontend.kernel.web.BackendErrorResponses.relay;

import de.greluc.krt.profit.basetool.frontend.loadout.client.LoadoutNoteBackendClient;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutNoteCreateRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutNoteMoveRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutNoteRequest;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * AJAX relay of the private notes of a loadout (REQ-LOADOUT-009); a backend refusal is relayed as
 * {@code application/problem+json}.
 */
@RestController
@RequestMapping(ShipLoadoutPageController.PAGE + "/{loadoutId}/notes")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Slf4j
public class LoadoutNoteRelayController {

  private static final String AJAX = "X-Requested-With=XMLHttpRequest";

  private final LoadoutNoteBackendClient notes;

  /**
   * Writes the first note of a slot.
   *
   * @param loadoutId the loadout
   * @param request the slot and the text
   * @return the stored note, or the relayed refusal
   */
  @PostMapping(headers = AJAX)
  public ResponseEntity<Object> createLoadoutNote(
      @PathVariable @NotNull UUID loadoutId,
      @RequestBody @NotNull LoadoutNoteCreateRequest request) {
    return relay(
        log,
        "create loadout note (ajax)",
        () -> ResponseEntity.status(HttpStatus.CREATED).body(notes.create(loadoutId, request)));
  }

  /**
   * Changes the text of a note.
   *
   * @param loadoutId the loadout
   * @param noteId the note
   * @param request the text and the counter the page last read
   * @return the changed note, or the relayed refusal
   */
  @PutMapping(value = "/{noteId}", headers = AJAX)
  public ResponseEntity<Object> changeLoadoutNote(
      @PathVariable @NotNull UUID loadoutId,
      @PathVariable @NotNull UUID noteId,
      @RequestBody @NotNull LoadoutNoteRequest request) {
    return relay(
        log,
        "change loadout note (ajax)",
        () -> ResponseEntity.ok(notes.change(loadoutId, noteId, request)));
  }

  /**
   * Moves a note whose slot is gone to another slot.
   *
   * @param loadoutId the loadout
   * @param noteId the note
   * @param request the slot and the counter the page last read
   * @return the moved note, or the relayed refusal
   */
  @PutMapping(value = "/{noteId}/slot", headers = AJAX)
  public ResponseEntity<Object> moveLoadoutNote(
      @PathVariable @NotNull UUID loadoutId,
      @PathVariable @NotNull UUID noteId,
      @RequestBody @NotNull LoadoutNoteMoveRequest request) {
    return relay(
        log,
        "move loadout note (ajax)",
        () -> ResponseEntity.ok(notes.move(loadoutId, noteId, request)));
  }

  /**
   * Deletes a note.
   *
   * @param loadoutId the loadout
   * @param noteId the note
   * @param version the counter the page last read
   * @return {@code 204}, or the relayed refusal
   */
  @DeleteMapping(value = "/{noteId}", headers = AJAX)
  public ResponseEntity<Object> deleteLoadoutNote(
      @PathVariable @NotNull UUID loadoutId,
      @PathVariable @NotNull UUID noteId,
      @RequestParam long version) {
    return relay(
        log,
        "delete loadout note (ajax)",
        () -> {
          notes.delete(loadoutId, noteId, version);
          return ResponseEntity.noContent().build();
        });
  }
}
