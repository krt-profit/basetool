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

package de.greluc.krt.profit.basetool.backend.starmap.web;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapRedirectReader;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.starmap.internal.StarmapRedirectDto;
import de.greluc.krt.profit.basetool.backend.starmap.internal.StarmapResponse;
import de.greluc.krt.profit.basetool.backend.starmap.internal.StarmapService;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The map objects of the starmap, open to every signed-in member (REQ-MAP-035). */
@RestController
@RequestMapping("/api/v1/starmap")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class StarmapController {

  private final StarmapService starmap;
  private final MapRedirectReader redirects;

  /**
   * Returns the star systems with their map objects; the frontend keeps the answer as one catalogue
   * and hands it out per system.
   *
   * @return the starmap
   */
  @GetMapping
  public StarmapResponse getStarmap() {
    return starmap.read();
  }

  /**
   * Returns the object the id of a merged or moved one leads to, so an old link still opens its
   * place (REQ-MAP-033).
   *
   * @param id the former id
   * @return the object; {@code 404} for an id that never was an object
   */
  @GetMapping("/redirects/{id}")
  public StarmapRedirectDto getRedirect(@PathVariable UUID id) {
    return new StarmapRedirectDto(
        Entities.require(redirects.redirectOf(id), "Starmap object not found"));
  }
}
