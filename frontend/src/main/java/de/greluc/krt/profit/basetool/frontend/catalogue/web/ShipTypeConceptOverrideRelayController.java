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

import de.greluc.krt.profit.basetool.frontend.catalogue.client.ShipTypeAdminBackendClient;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ConceptOverrideRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CacheDomain;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CatalogueCacheEviction;
import de.greluc.krt.profit.basetool.frontend.kernel.security.Roles;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * AJAX relay of the ship-data page's concept-ship override (REQ-P4K-081) to {@code PUT
 * /api/v1/ship-types/{id}/concept-override}; a backend refusal is relayed as {@code
 * application/problem+json} with the backend's status and problem code.
 */
@RestController
@RequiredArgsConstructor
@PreAuthorize("hasRole('" + Roles.ADMIN + "')")
@Slf4j
public class ShipTypeConceptOverrideRelayController {

  /** Writes a ship type's concept-ship override. */
  private final ShipTypeAdminBackendClient shipTypeAdminClient;

  /** Evicts the ship-type caches after an override change. */
  private final CatalogueCacheEviction cacheEviction;

  /**
   * Sets a ship type's concept-ship override, with the permission of the hide toggle. A success
   * evicts the frontend's ship-type caches, so the pickers drop or offer the type at once; a stale
   * counter is relayed as the backend's {@code 409}.
   *
   * @param id ship type id
   * @param request the override wanted and the counter the page last showed
   * @return the ship type after the change, or the relayed backend {@code problem+json}
   */
  @PostMapping("/ship-data/ship-types/{id}/concept-override")
  public ResponseEntity<Object> setConceptOverride(
      @PathVariable @NotNull UUID id, @RequestBody @Valid @NotNull ConceptOverrideRequest request) {
    return relay(
        log,
        "update ShipType concept override (ajax)",
        () -> {
          ShipTypeDto updated = shipTypeAdminClient.setConceptOverride(id, request);
          cacheEviction.evict(CacheDomain.SHIP_TYPE);
          return ResponseEntity.ok(updated);
        });
  }
}
