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

package de.greluc.krt.profit.basetool.frontend.traderoute.web;

import static de.greluc.krt.profit.basetool.frontend.kernel.web.BackendErrorResponses.relay;

import de.greluc.krt.profit.basetool.frontend.traderoute.client.MissionRouteBackendClient;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Hands the operation page the trade routes of its missions (REQ-TRADE-104). */
@RestController
@RequestMapping("/api/proxy/operations/{operationId}/trade-routes")
@RequiredArgsConstructor
@Slf4j
@PreAuthorize("hasAnyRole('KRT_MEMBER', 'ADMIN')")
public class OperationRouteProxyController {

  private final MissionRouteBackendClient routes;

  /**
   * Lists the routes of the operation's missions.
   *
   * @param operationId the operation
   * @return the missions that hold routes, or the backend's failure
   */
  @GetMapping
  @NotNull
  public ResponseEntity<Object> list(@PathVariable @NotNull UUID operationId) {
    return relay(
        log,
        "Listing an operation's routes",
        () ->
            ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(routes.ofOperation(operationId)));
  }
}
