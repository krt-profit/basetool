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

import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.starmap.internal.StarmapPlaceDto;
import de.greluc.krt.profit.basetool.backend.starmap.internal.StarmapPlaceService;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The details of the places on the starmap, open to every signed-in member (REQ-MAP-015). */
@RestController
@RequestMapping("/api/v1/starmap/places")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class StarmapPlaceController {

  private final StarmapPlaceService places;

  /**
   * Returns a place's head and overview.
   *
   * @param id the starmap object
   * @return the place; {@code 404} for an object the starmap neither shows nor lists
   */
  @GetMapping("/{id}")
  public StarmapPlaceDto getPlace(@PathVariable UUID id) {
    return places
        .read(id)
        .orElseThrow(() -> new NotFoundException("Place not found on the starmap"));
  }
}
