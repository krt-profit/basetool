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
import de.greluc.krt.profit.basetool.frontend.loadout.client.MemberLoadoutBackendClient;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** Deletes a member's loadout for an administrator (REQ-LOADOUT-036). */
@RestController
@RequiredArgsConstructor
@PreAuthorize("hasRole('" + Roles.ADMIN + "')")
@Slf4j
public class MemberLoadoutRelayController {

  private final MemberLoadoutBackendClient loadouts;

  /**
   * Deletes one of the member's loadouts.
   *
   * @param memberId the member
   * @param loadoutId the loadout
   * @return {@code 204}, or the relayed refusal
   */
  @DeleteMapping(
      value = "/admin/members/{memberId}/hangar/loadouts/{loadoutId}",
      headers = "X-Requested-With=XMLHttpRequest")
  public ResponseEntity<Object> deleteMemberLoadout(
      @PathVariable @NotNull UUID memberId, @PathVariable @NotNull UUID loadoutId) {
    return relay(
        log,
        "delete member's loadout (ajax)",
        () -> {
          loadouts.delete(memberId, loadoutId);
          return ResponseEntity.noContent().build();
        });
  }
}
