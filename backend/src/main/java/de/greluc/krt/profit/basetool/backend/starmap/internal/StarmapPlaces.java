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
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapPlaceReader;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Finds the places whose details a member may open on the starmap. */
@Component
@RequiredArgsConstructor
class StarmapPlaces {

  private final MapPlaceReader places;

  /**
   * Finds a place that is in the game and that the starmap shows or lists.
   *
   * @param id the starmap object
   * @return the place, or empty for any other object
   */
  @NotNull
  Optional<MapObjectFacts> inGame(@NotNull UUID id) {
    return withStanding(id, standing -> standing.mark() != MapObjectMark.NOT_IN_GAME);
  }

  /**
   * Finds a place that the starmap shows or lists, whether or not it is still in the game.
   *
   * @param id the starmap object
   * @return the place, or empty for any other object
   */
  @NotNull
  Optional<MapObjectFacts> onMap(@NotNull UUID id) {
    return withStanding(id, _ -> true);
  }

  @NotNull
  private Optional<MapObjectFacts> withStanding(
      @NotNull UUID id, @NotNull Predicate<MapObjectStanding> wanted) {
    return places
        .facts(id)
        .filter(facts -> facts.systemId() != null)
        .filter(facts -> {
          MapObjectStanding standing = MapObjectStanding.of(facts.presence());
          return standing != null && wanted.test(standing);
        });
  }
}
