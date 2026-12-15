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

import de.greluc.krt.profit.basetool.frontend.kernel.security.Roles;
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
 * AJAX relay of the admin's member tab „Ruf" to {@code /api/v1/reputation/admin/users/{userId}}
 * (REQ-REP-003, REQ-REP-006); a backend refusal is relayed as {@code application/problem+json}.
 */
@RestController
@RequestMapping(AdminMemberReputationPageController.PAGE + ReputationRelayController.SCOPE)
@RequiredArgsConstructor
@PreAuthorize("hasRole('" + Roles.ADMIN + "')")
@Slf4j
public class AdminMemberReputationRelayController {

  /** Sends the writes. */
  private final ReputationBackendClient reputationClient;

  /**
   * Stores the member's standing in one scope of one faction.
   *
   * @param userId the member
   * @param factionId the {@code faction_reputation.id}
   * @param scopeId the {@code reputation_scope.id}
   * @param request the standing and the version the page last saw
   * @return the stored standing, or the relayed backend refusal ({@code 400} off the ladder, {@code
   *     404} for an unlisted faction or scope, {@code 409} for a stale version)
   */
  @PutMapping(headers = "X-Requested-With=XMLHttpRequest")
  public ResponseEntity<Object> setMemberStanding(
      @PathVariable @NotNull UUID userId,
      @PathVariable @NotNull UUID factionId,
      @PathVariable @NotNull UUID scopeId,
      @RequestBody @NotNull MemberReputationSetRequest request) {
    return relay(
        log,
        "set reputation standing of member " + userId + " (ajax)",
        () ->
            ResponseEntity.ok(
                reputationClient.setMemberStanding(userId, factionId, scopeId, request)));
  }

  /**
   * Clears the member's standing in one scope of one faction.
   *
   * @param userId the member
   * @param factionId the {@code faction_reputation.id}
   * @param scopeId the {@code reputation_scope.id}
   * @param version the version of the standing the page last saw
   * @return {@code 204}, or the relayed backend refusal ({@code 409} when the standing is gone or
   *     changed)
   */
  @DeleteMapping(headers = "X-Requested-With=XMLHttpRequest")
  public ResponseEntity<Object> clearMemberStanding(
      @PathVariable @NotNull UUID userId,
      @PathVariable @NotNull UUID factionId,
      @PathVariable @NotNull UUID scopeId,
      @RequestParam long version) {
    return relay(
        log,
        "clear reputation standing of member " + userId + " (ajax)",
        () -> {
          reputationClient.clearMemberStanding(userId, factionId, scopeId, version);
          return ResponseEntity.noContent().build();
        });
  }
}
