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

import static de.greluc.krt.profit.basetool.frontend.kernel.web.BackendErrorResponses.withBackendStatus;

import de.greluc.krt.profit.basetool.frontend.starmap.client.StarmapPageBackendClient;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapOverview;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapResponse;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapSystemDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapSystemView;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * The reads of the starmap page (REQ-MAP-013): the overview, and each star system on its own. A
 * system carries its checksum as a weak {@code ETag}, so a browser that knows it receives a {@code
 * 304} without a body.
 */
@RestController
@RequestMapping(StarmapPageController.PAGE)
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class StarmapDataController {

  /** Reads the cached starmap. */
  private final StarmapPageBackendClient starmapClient;

  /**
   * Reads the star systems with their counts and checksums, and the jump connections.
   *
   * @return the overview
   */
  @GetMapping("/overview")
  @NotNull
  public StarmapOverview overview() {
    return StarmapOverview.of(starmap());
  }

  /**
   * Reads the map objects of one star system.
   *
   * @param id the star system
   * @return the system; {@code 304} when the request names its checksum
   * @throws ResponseStatusException {@code 404} for a system the starmap does not show
   */
  @GetMapping("/systems/{id}")
  @NotNull
  public ResponseEntity<StarmapSystemView> system(@PathVariable @NotNull UUID id) {
    StarmapSystemDto system =
        starmap().systems().stream()
            .filter(candidate -> id.equals(candidate.id()))
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noCache().cachePrivate())
        .eTag("W/\"" + system.checksum() + "\"")
        .body(
            new StarmapSystemView(
                system.id(), system.checksum(), system.objects(), BodyTones.of(system)));
  }

  @NotNull
  private StarmapResponse starmap() {
    StarmapResponse starmap = withBackendStatus(starmapClient::starmap);
    if (starmap == null) {
      throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The backend sent no starmap.");
    }
    return starmap;
  }
}
