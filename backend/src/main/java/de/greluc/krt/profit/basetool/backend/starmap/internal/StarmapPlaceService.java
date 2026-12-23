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

package de.greluc.krt.profit.basetool.backend.starmap.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapPlaceReader;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;

/** Reads the details of the places the starmap shows or lists (REQ-MAP-015). */
@Service
@RequiredArgsConstructor
public class StarmapPlaceService {

  private final MapPlaceReader places;

  /**
   * Reads a place's head and overview.
   *
   * @param id the starmap object
   * @return the place, or empty for an object that appears nowhere on the starmap
   */
  @NotNull
  public Optional<StarmapPlaceDto> read(@NotNull UUID id) {
    return places
        .details(id)
        .flatMap(details ->
            Optional.ofNullable(MapObjectStanding.of(details.facts()))
                .filter(_ -> details.facts().systemId() != null)
                .map(standing ->
                    standing.mark() == MapObjectMark.NOT_IN_GAME
                        ? StarmapPlaceDto.notInGame(id)
                        : StarmapPlaceDto.of(details)));
  }
}
