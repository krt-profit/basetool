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

package de.greluc.krt.profit.basetool.frontend.reputation.web;

import static de.greluc.krt.profit.basetool.frontend.kernel.web.BackendErrorResponses.relay;

import de.greluc.krt.profit.basetool.frontend.reputation.client.ReputationBackendClient;
import de.greluc.krt.profit.basetool.frontend.reputation.model.MemberReputationSetRequest;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * AJAX relay of „Mein Ruf" to {@code /api/v1/reputation/me} (REQ-REP-002, REQ-REP-006): the
 * caller's standing per scope of a faction is stored or cleared; a backend refusal is relayed as
 * {@code application/problem+json}.
 */
@RestController
@RequestMapping(ReputationPageController.PAGE + ReputationRelayController.SCOPE)
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Slf4j
public class ReputationRelayController {

  /** The path of one scope of one faction below a reputation page. */
  static final String SCOPE = "/factions/{factionId}/scopes/{scopeId}";

  /** Sends the writes. */
  private final ReputationBackendClient reputationClient;

  /**
   * Stores the caller's standing in one scope of one faction.
   *
   * @param factionId the {@code faction_reputation.id}
   * @param scopeId the {@code reputation_scope.id}
   * @param request the standing and the version the page last saw
   * @return the stored standing, or the relayed backend refusal ({@code 400} off the ladder, {@code
   *     404} for an unlisted faction or scope, {@code 409} for a stale version)
   */
  @PutMapping(headers = "X-Requested-With=XMLHttpRequest")
  public ResponseEntity<Object> setOwnStanding(
      @PathVariable @NotNull UUID factionId,
      @PathVariable @NotNull UUID scopeId,
      @RequestBody @NotNull MemberReputationSetRequest request) {
    return relay(
        log,
        "set own reputation standing (ajax)",
        () -> ResponseEntity.ok(reputationClient.setOwnStanding(factionId, scopeId, request)));
  }

  /**
   * Clears the caller's standing in one scope of one faction.
   *
   * @param factionId the {@code faction_reputation.id}
   * @param scopeId the {@code reputation_scope.id}
   * @param version the version of the standing the page last saw
   * @return {@code 204}, or the relayed backend refusal ({@code 409} when the standing is gone or
   *     changed)
   */
  @DeleteMapping(headers = "X-Requested-With=XMLHttpRequest")
  public ResponseEntity<Object> clearOwnStanding(
      @PathVariable @NotNull UUID factionId,
      @PathVariable @NotNull UUID scopeId,
      @RequestParam long version) {
    return relay(
        log,
        "clear own reputation standing (ajax)",
        () -> {
          reputationClient.clearOwnStanding(factionId, scopeId, version);
          return ResponseEntity.noContent().build();
        });
  }
}
