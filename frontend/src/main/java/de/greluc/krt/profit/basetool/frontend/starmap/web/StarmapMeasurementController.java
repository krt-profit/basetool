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

package de.greluc.krt.profit.basetool.frontend.starmap.web;

import static de.greluc.krt.profit.basetool.frontend.kernel.web.BackendErrorResponses.relay;

import de.greluc.krt.profit.basetool.frontend.starmap.client.StarmapPageBackendClient;
import de.greluc.krt.profit.basetool.frontend.starmap.model.MeasurementRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Relays the measurements of the starmap page (REQ-MAP-007). */
@Slf4j
@RestController
@RequestMapping(StarmapPageController.PAGE + "/measurements")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class StarmapMeasurementController {

  /** Measures. */
  private final StarmapPageBackendClient starmapClient;

  /**
   * Measures the way over a chain of points. It changes nothing.
   *
   * @param request the points and conditions, which the backend checks
   * @return the sections and the total, or the backend's refusal with its reason and {@code
   *     Retry-After}
   */
  @PostMapping
  @NotNull
  public ResponseEntity<Object> measure(@RequestBody @NotNull MeasurementRequest request) {
    return relay(
        log,
        "Measuring on the starmap",
        () ->
            ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(starmapClient.measure(request)));
  }
}
