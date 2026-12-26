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
import de.greluc.krt.profit.basetool.frontend.loadout.client.MissionLoadoutBackendClient;
import de.greluc.krt.profit.basetool.frontend.loadout.model.MissionUnitLoadoutRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Relays the owner's choice of a loadout for a mission (REQ-MISSION-040). */
@RestController
@RequiredArgsConstructor
@PreAuthorize("hasRole('" + Roles.ADMIN + "')")
@Slf4j
public class MissionLoadoutRelayController {

  private final MissionLoadoutBackendClient loadouts;

  /**
   * Chooses the loadout of an own ship.
   *
   * @param missionId the mission
   * @param unitId the unit
   * @param request the loadout, or none, and the counter
   * @return the choice after the write, or the relayed refusal
   */
  @PutMapping(
      value = "/missions/{missionId}/units/{unitId}/loadout",
      headers = "X-Requested-With=XMLHttpRequest")
  public ResponseEntity<Object> chooseMissionLoadout(
      @PathVariable @NotNull UUID missionId,
      @PathVariable @NotNull UUID unitId,
      @Valid @RequestBody @NotNull MissionUnitLoadoutRequest request) {
    return relay(
        log,
        "choose mission loadout (ajax)",
        () -> ResponseEntity.ok(loadouts.choose(missionId, unitId, request)));
  }
}
