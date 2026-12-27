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

import de.greluc.krt.profit.basetool.frontend.loadout.client.LoadoutBackendClient;
import de.greluc.krt.profit.basetool.frontend.loadout.client.LoadoutShareBackendClient;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutCopyRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutEquipmentRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutLabelRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutMoveDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutMoveOutcome;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutMoveRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutValueReportRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotPartDto;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * AJAX relay of the loadout page to {@code /api/v1/loadouts} (REQ-LOADOUT-027); a backend refusal
 * is relayed as {@code application/problem+json}.
 */
@RestController
@RequestMapping(ShipLoadoutPageController.PAGE)
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Slf4j
public class ShipLoadoutRelayController {

  private static final String AJAX = "X-Requested-With=XMLHttpRequest";

  private final LoadoutBackendClient loadouts;
  private final LoadoutShareBackendClient shares;

  /**
   * Creates a loadout that equals the default loadout.
   *
   * @param shipId the ship
   * @param request its name and link
   * @return the created loadout, or the relayed refusal
   */
  @PostMapping(headers = AJAX)
  public ResponseEntity<Object> createLoadout(
      @PathVariable @NotNull UUID shipId, @RequestBody @NotNull LoadoutCreateRequest request) {
    return relay(
        log,
        "create loadout (ajax)",
        () -> ResponseEntity.status(HttpStatus.CREATED).body(loadouts.create(shipId, request)));
  }

  /**
   * Copies a loadout on the same ship.
   *
   * @param loadoutId the loadout to copy
   * @param request the name of the copy
   * @return the copy, or the relayed refusal
   */
  @PostMapping(value = "/{loadoutId}/copies", headers = AJAX)
  public ResponseEntity<Object> copyLoadout(
      @PathVariable @NotNull UUID loadoutId, @RequestBody @NotNull LoadoutCopyRequest request) {
    return relay(
        log,
        "copy loadout (ajax)",
        () -> ResponseEntity.status(HttpStatus.CREATED).body(loadouts.copy(loadoutId, request)));
  }

  /**
   * Changes a loadout's name and link.
   *
   * @param loadoutId the loadout
   * @param request the name, the link and the counter the page last read
   * @return the changed loadout, or the relayed refusal
   */
  @PutMapping(value = "/{loadoutId}/label", headers = AJAX)
  public ResponseEntity<Object> labelLoadout(
      @PathVariable @NotNull UUID loadoutId, @RequestBody @NotNull LoadoutLabelRequest request) {
    return relay(
        log, "label loadout (ajax)", () -> ResponseEntity.ok(loadouts.label(loadoutId, request)));
  }

  /**
   * Replaces everything a loadout sets.
   *
   * @param loadoutId the loadout
   * @param request the slots, the paint, the weapon assignments and the counter last read
   * @return what the loadout sets now, or the relayed refusal
   */
  @PutMapping(value = "/{loadoutId}/equipment", headers = AJAX)
  public ResponseEntity<Object> saveLoadoutEquipment(
      @PathVariable @NotNull UUID loadoutId,
      @RequestBody @NotNull LoadoutEquipmentRequest request) {
    return relay(
        log,
        "save loadout equipment (ajax)",
        () -> ResponseEntity.ok(loadouts.saveEquipment(loadoutId, request)));
  }

  /**
   * Moves an entry with everything below it to another slot.
   *
   * @param loadoutId the loadout
   * @param request the two slots, the confirmation and the counter the page last read
   * @param locale the page's language
   * @return the names of what did not fit and stayed, or the relayed refusal
   */
  @PostMapping(value = "/{loadoutId}/moves", headers = AJAX)
  public ResponseEntity<Object> moveLoadoutEntry(
      @PathVariable @NotNull UUID loadoutId,
      @RequestBody @NotNull LoadoutMoveRequest request,
      @NotNull Locale locale) {
    return relay(
        log,
        "move loadout entry (ajax)",
        () -> ResponseEntity.ok(outcome(loadouts.move(loadoutId, request), locale)));
  }

  private static @NotNull LoadoutMoveOutcome outcome(
      @Nullable LoadoutMoveDto moved, @NotNull Locale locale) {
    return new LoadoutMoveOutcome(
        moved == null
            ? List.of()
            : moved.stayed().stream()
                .map(SlotPartDto::part)
                .filter(Objects::nonNull)
                .map(part -> part.displayName(locale))
                .toList());
  }

  /**
   * Marks the ship's active loadout, or none.
   *
   * @param shipId the ship
   * @param request the loadout and the counter the page last read
   * @return the active loadout, or the relayed refusal
   */
  @PutMapping(value = "/active", headers = AJAX)
  public ResponseEntity<Object> activateLoadout(
      @PathVariable @NotNull UUID shipId, @RequestBody @NotNull ActiveLoadoutRequest request) {
    return relay(
        log,
        "mark active loadout (ajax)",
        () -> ResponseEntity.ok(loadouts.activate(shipId, request)));
  }

  /**
   * Deletes a loadout with its notes.
   *
   * @param loadoutId the loadout
   * @return {@code 204}, or the relayed refusal
   */
  @DeleteMapping(value = "/{loadoutId}", headers = AJAX)
  public ResponseEntity<Object> deleteLoadout(@PathVariable @NotNull UUID loadoutId) {
    return relay(
        log,
        "delete loadout (ajax)",
        () -> {
          loadouts.delete(loadoutId);
          return ResponseEntity.noContent().build();
        });
  }

  /**
   * Reports a wrong value of a loadout.
   *
   * @param loadoutId the loadout
   * @param request the value, the number the game showed and the slots on view
   * @return {@code 204}, or the relayed refusal
   */
  @PostMapping(value = "/{loadoutId}/value-reports", headers = AJAX)
  public ResponseEntity<Object> reportLoadoutValue(
      @PathVariable @NotNull UUID loadoutId,
      @RequestBody @NotNull LoadoutValueReportRequest request) {
    return relay(
        log,
        "report loadout value (ajax)",
        () -> {
          loadouts.reportValue(loadoutId, request);
          return ResponseEntity.noContent().build();
        });
  }

  /**
   * Shares a loadout by code, or answers with its running share.
   *
   * @param loadoutId the loadout
   * @return the share, or the relayed refusal
   */
  @PutMapping(value = "/{loadoutId}/share", headers = AJAX)
  public ResponseEntity<Object> shareLoadout(@PathVariable @NotNull UUID loadoutId) {
    return relay(log, "share loadout (ajax)", () -> ResponseEntity.ok(shares.share(loadoutId)));
  }

  /**
   * Ends the share of a loadout.
   *
   * @param loadoutId the loadout
   * @return {@code 204}, or the relayed refusal
   */
  @DeleteMapping(value = "/{loadoutId}/share", headers = AJAX)
  public ResponseEntity<Object> endLoadoutShare(@PathVariable @NotNull UUID loadoutId) {
    return relay(
        log,
        "end loadout share (ajax)",
        () -> {
          shares.endShare(loadoutId);
          return ResponseEntity.noContent().build();
        });
  }
}
