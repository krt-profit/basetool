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

import de.greluc.krt.profit.basetool.frontend.kernel.security.Roles;
import de.greluc.krt.profit.basetool.frontend.loadout.client.LoadoutReportBackendClient;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutReportsCloseRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ValueReportsCloseRequest;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The writes of the page „Loadout-Meldungen" and of an administrator on a share. */
@RestController
@RequestMapping(AdminLoadoutReportsPageController.PAGE)
@RequiredArgsConstructor
@PreAuthorize("hasRole('" + Roles.ADMIN + "')")
@Slf4j
public class AdminLoadoutReportsRelayController {

  private static final String AJAX = "X-Requested-With=XMLHttpRequest";

  private final LoadoutReportBackendClient reports;

  /**
   * Closes the open reports of a shared loadout.
   *
   * @param loadoutId the loadout
   * @param request the outcome and how many reports the page showed
   * @return {@code 204}, or the relayed refusal
   */
  @PostMapping(value = "/shares/{loadoutId}/close", headers = AJAX)
  public ResponseEntity<Object> closeShareReports(
      @PathVariable @NotNull UUID loadoutId,
      @RequestBody @NotNull LoadoutReportsCloseRequest request) {
    return done("close loadout reports (ajax)", () -> reports.closeShare(loadoutId, request));
  }

  /**
   * Ends the share of a member's loadout.
   *
   * @param loadoutId the loadout
   * @return {@code 204}, or the relayed refusal
   */
  @DeleteMapping(value = "/shares/{loadoutId}", headers = AJAX)
  public ResponseEntity<Object> endMemberShare(@PathVariable @NotNull UUID loadoutId) {
    return done("end member's loadout share (ajax)", () -> reports.endShare(loadoutId));
  }

  /**
   * Closes the open reports of a value.
   *
   * @param request the value, the outcome and how many reports the page showed
   * @return {@code 204}, or the relayed refusal
   */
  @PostMapping(value = "/values/close", headers = AJAX)
  public ResponseEntity<Object> closeValueReports(
      @RequestBody @NotNull ValueReportsCloseRequest request) {
    return done("close value reports (ajax)", () -> reports.closeValue(request));
  }

  /**
   * Bans a member from sharing by code.
   *
   * @param memberId the member
   * @return {@code 204}, or the relayed refusal
   */
  @PutMapping(value = "/bans/{memberId}", headers = AJAX)
  public ResponseEntity<Object> banFromSharing(@PathVariable @NotNull UUID memberId) {
    return done("ban from sharing (ajax)", () -> reports.ban(memberId));
  }

  /**
   * Lifts a member's ban.
   *
   * @param memberId the member
   * @return {@code 204}, or the relayed refusal
   */
  @DeleteMapping(value = "/bans/{memberId}", headers = AJAX)
  public ResponseEntity<Object> liftSharingBan(@PathVariable @NotNull UUID memberId) {
    return done("lift sharing ban (ajax)", () -> reports.lift(memberId));
  }

  private static ResponseEntity<Object> done(@NotNull String action, @NotNull Runnable write) {
    return relay(
        log,
        action,
        () -> {
          write.run();
          return ResponseEntity.noContent().build();
        });
  }
}
