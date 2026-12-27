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

import de.greluc.krt.profit.basetool.frontend.kernel.layout.QuickAccessHit;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.QuickAccessSearchContributor;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.QuickAccessSearchKind;
import de.greluc.krt.profit.basetool.frontend.starmap.client.StarmapPageBackendClient;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapResponse;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Finds places among the cached map objects, so a hit is an object the starmap shows every member
 * (REQ-UI-033, REQ-MAP-022).
 */
@Component
@Order(6)
@RequiredArgsConstructor
public class PlaceQuickAccessSearchContributor implements QuickAccessSearchContributor {

  /** Reads the cached starmap. */
  private final StarmapPageBackendClient starmapClient;

  private final AtomicReference<StarmapPlaceIndex> index = new AtomicReference<>();

  /**
   * Searches places.
   *
   * @return {@link QuickAccessSearchKind#PLACE}
   */
  @Override
  public @NotNull QuickAccessSearchKind kind() {
    return QuickAccessSearchKind.PLACE;
  }

  /**
   * Finds the places whose names, terminals or shops contain the term.
   *
   * @param query the search term
   * @param limit the most hits to return
   * @return the places as hits on the starmap, without status or date
   */
  @Override
  public @NotNull List<QuickAccessHit> results(@NotNull String query, int limit) {
    StarmapResponse starmap = starmapClient.starmap();
    if (starmap == null) {
      return List.of();
    }
    return index
        .updateAndGet(known -> StarmapPlaceIndex.of(starmap, known))
        .find(query, limit)
        .stream()
        .map(place -> new QuickAccessHit(mapHref(place), place.name(), place.foundBy(), null, null))
        .toList();
  }

  private static @NotNull String mapHref(@NotNull StarmapPlaceIndex.Place place) {
    return UriComponentsBuilder.fromPath(StarmapPageController.PAGE)
        .queryParam("object", place.id())
        .queryParam("tab", "overview")
        .toUriString();
  }
}
