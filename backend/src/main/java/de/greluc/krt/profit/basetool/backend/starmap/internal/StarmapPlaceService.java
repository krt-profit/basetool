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

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectVisibility;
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
   * @return the place, one the last import no longer has with its name alone (REQ-MAP-009), or
   *     empty for an object that appears nowhere on the starmap
   */
  @NotNull
  public Optional<StarmapPlaceDto> read(@NotNull UUID id) {
    return places
        .details(id)
        .flatMap(details -> {
          MapObjectFacts facts = details.facts();
          if (facts.visibility() == MapObjectVisibility.RETIRED) {
            return Optional.of(StarmapPlaceDto.notInGame(facts));
          }
          return facts.systemId() == null || MapObjectStanding.of(facts.presence()) == null
              ? Optional.empty()
              : Optional.of(StarmapPlaceDto.of(details));
        });
  }
}
