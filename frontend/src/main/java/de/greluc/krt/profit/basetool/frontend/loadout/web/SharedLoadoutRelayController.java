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

import de.greluc.krt.profit.basetool.frontend.loadout.client.LoadoutShareBackendClient;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutShareReportForm;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutShareReportRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutTakeOverForm;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutTakeOverRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The two writes of a member on a shared loadout (REQ-LOADOUT-039, REQ-LOADOUT-041). */
@RestController
@RequestMapping(SharedLoadoutController.PAGE)
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Slf4j
public class SharedLoadoutRelayController {

  private static final String AJAX = "X-Requested-With=XMLHttpRequest";

  private final LoadoutShareBackendClient shares;

  /**
   * Copies the shared loadout onto one of the caller's ships.
   *
   * @param code the code
   * @param form the ship and the name
   * @return the new loadout, or the relayed refusal
   */
  @PostMapping(value = "/take-over", headers = AJAX)
  public ResponseEntity<Object> takeOverLoadout(
      @PathVariable @NotNull String code, @RequestBody @NotNull LoadoutTakeOverForm form) {
    return relay(
        log,
        "take over shared loadout (ajax)",
        () ->
            ResponseEntity.status(HttpStatus.CREATED)
                .body(
                    shares.takeOver(new LoadoutTakeOverRequest(code, form.shipId(), form.name()))));
  }

  /**
   * Reports the shared loadout to the administrators.
   *
   * @param code the code
   * @param form the sentence
   * @return {@code 204}, or the relayed refusal
   */
  @PostMapping(value = "/reports", headers = AJAX)
  public ResponseEntity<Object> reportLoadout(
      @PathVariable @NotNull String code, @RequestBody @NotNull LoadoutShareReportForm form) {
    return relay(
        log,
        "report shared loadout (ajax)",
        () -> {
          shares.report(new LoadoutShareReportRequest(code, form.text()));
          return ResponseEntity.noContent().build();
        });
  }
}
