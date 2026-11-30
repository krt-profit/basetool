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

package de.greluc.krt.profit.basetool.frontend.catalogue.web;

import static de.greluc.krt.profit.basetool.frontend.kernel.web.BackendErrorResponses.relay;

import de.greluc.krt.profit.basetool.frontend.catalogue.client.LoanerMatrixBackendClient;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerPairOverrideRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerShipTypeOptionDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerTextConfirmationRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerTextIgnoreRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerTextMappingRequest;
import de.greluc.krt.profit.basetool.frontend.kernel.security.Roles;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * AJAX relay of the page „Loaner-Matrix" to {@code /api/v1/catalog/admin/loaner-matrix}: "read
 * now", applying a revision past the half-rows threshold, the rollback with its dry run, the type
 * picker's search, the texts' mapping writes and the pair overrides (REQ-HANGAR-025…033,
 * REQ-HANGAR-038…040). A backend refusal is relayed as {@code application/problem+json} with the
 * backend's status and code.
 */
@RestController
@RequestMapping(AdminLoanerMatrixPageController.PATH)
@RequiredArgsConstructor
@PreAuthorize("hasRole('" + Roles.ADMIN + "')")
@Slf4j
public class AdminLoanerMatrixRelayController {

  /** The header every relay requires, so a plain navigation never reaches one. */
  private static final String XHR = "X-Requested-With=XMLHttpRequest";

  /** Reads and writes the matrix. */
  private final LoanerMatrixBackendClient loanerMatrixClient;

  /**
   * Relays "read now"; a running sync answers {@code 409}.
   *
   * @return what the read came to, or the relayed backend {@code problem+json}
   */
  @PostMapping(value = "/read", headers = XHR)
  public ResponseEntity<Object> readNow() {
    return relay(
        log,
        "read the RSI loaner article (ajax)",
        () -> ResponseEntity.ok(loanerMatrixClient.readNow()));
  }

  /**
   * Relays applying the revision that waits past the half-rows threshold; one that no longer waits
   * answers {@code 409}.
   *
   * @param id the revision the administrator confirmed
   * @return the revision, now in force, or the relayed backend {@code problem+json}
   */
  @PostMapping(value = "/revisions/{id}/apply", headers = XHR)
  public ResponseEntity<Object> applyRevision(@PathVariable @NotNull UUID id) {
    return relay(
        log,
        "apply loaner matrix revision (ajax)",
        () -> ResponseEntity.ok(loanerMatrixClient.applyRevision(id)));
  }

  /**
   * Relays the dry run of putting an earlier kept revision in force again, for the danger
   * confirmation; one that cannot be applied again answers {@code 409}.
   *
   * @param id the revision
   * @return the dry run, or the relayed backend {@code problem+json}
   */
  @GetMapping(value = "/revisions/{id}/impact", headers = XHR)
  public ResponseEntity<Object> rollbackImpact(@PathVariable @NotNull UUID id) {
    return relay(
        log,
        "preview loaner matrix rollback (ajax)",
        () -> ResponseEntity.ok(loanerMatrixClient.rollbackImpact(id)));
  }

  /**
   * Relays putting an earlier kept revision in force again; one that cannot be applied again
   * answers {@code 409}.
   *
   * @param id the revision the administrator confirmed
   * @return the revision with what the rollback did, or the relayed backend {@code problem+json}
   */
  @PostMapping(value = "/revisions/{id}/rollback", headers = XHR)
  public ResponseEntity<Object> rollback(@PathVariable @NotNull UUID id) {
    return relay(
        log,
        "roll loaner matrix back (ajax)",
        () -> ResponseEntity.ok(loanerMatrixClient.rollback(id)));
  }

  /**
   * Relays setting or clearing the override of one pair; a stale counter answers {@code 409}, a
   * broken entry check {@code 400}.
   *
   * @param request the pair, the setting and the counter the page last showed
   * @return the pair after the write with its effect, or the relayed backend {@code problem+json}
   */
  @PostMapping(value = "/pairs", headers = XHR)
  public ResponseEntity<Object> setPairOverride(
      @RequestBody @Valid @NotNull LoanerPairOverrideRequest request) {
    return relay(
        log,
        "set loaner pair override (ajax)",
        () -> ResponseEntity.ok(loanerMatrixClient.setPairOverride(request)));
  }

  /**
   * Searches the ship types a text of a kind may map to, for the type picker.
   *
   * @param kind {@code SHIP} or {@code LOANER}
   * @param query the part of the name typed
   * @return the matching ship types by name
   */
  @GetMapping(value = "/ship-types", headers = XHR)
  public @NotNull List<LoanerShipTypeOptionDto> shipTypes(
      @RequestParam @NotNull String kind,
      @RequestParam(name = "q", defaultValue = "") @NotNull String query) {
    return loanerMatrixClient.shipTypes(kind, query);
  }

  /**
   * Relays a text's mapping: confirming an open text, changing a confirmed one or mapping an
   * ignored one.
   *
   * @param id the text
   * @param request the ship types and the counter the page last showed
   * @return the text after the write, or the relayed backend {@code problem+json}
   */
  @PostMapping(value = "/texts/{id}/mapping", headers = XHR)
  public ResponseEntity<Object> mapText(
      @PathVariable @NotNull UUID id,
      @RequestBody @Valid @NotNull LoanerTextMappingRequest request) {
    return relay(
        log,
        "map loaner matrix text (ajax)",
        () -> ResponseEntity.ok(loanerMatrixClient.mapText(id, request)));
  }

  /**
   * Relays setting a text to ignore.
   *
   * @param id the text
   * @param request the counter the page last showed
   * @return the text after the write, or the relayed backend {@code problem+json}
   */
  @PostMapping(value = "/texts/{id}/ignore", headers = XHR)
  public ResponseEntity<Object> ignoreText(
      @PathVariable @NotNull UUID id,
      @RequestBody @Valid @NotNull LoanerTextIgnoreRequest request) {
    return relay(
        log,
        "ignore loaner matrix text (ajax)",
        () -> ResponseEntity.ok(loanerMatrixClient.ignoreText(id, request)));
  }

  /**
   * Relays the confirmation of the selected open texts.
   *
   * @param request the selected texts with their mappings and counters
   * @return how many texts were confirmed, or the relayed backend {@code problem+json}
   */
  @PostMapping(value = "/texts/confirm", headers = XHR)
  public ResponseEntity<Object> confirmTexts(
      @RequestBody @Valid @NotNull LoanerTextConfirmationRequest request) {
    return relay(
        log,
        "confirm loaner matrix texts (ajax)",
        () -> ResponseEntity.ok(loanerMatrixClient.confirmTexts(request)));
  }
}
