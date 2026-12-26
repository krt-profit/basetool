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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectPair;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueRedirectReader;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads the aliases of each catalogue kind from its redirect table. A merge repoints the aliases of
 * the retired row, so every alias already names the final survivor.
 */
@Service
@RequiredArgsConstructor
class CatalogueRedirectService implements CatalogueRedirectReader {

  /** The aliases of merged game items. */
  private final GameItemRedirectRepository items;

  /** The aliases of merged manufacturers. */
  private final ManufacturerRedirectRepository manufacturers;

  /** The aliases of merged ship types. */
  private final ShipTypeRedirectRepository shipTypes;

  /** The aliases of merged materials. */
  private final MaterialRedirectRepository materials;

  /** The former ids of the starmap objects that carry a storage place. */
  private final StarmapObjectRedirectRepository starmapObjects;

  @NotNull
  @Unmodifiable
  @Override
  @Transactional(readOnly = true)
  public List<CatalogueRedirectPair> redirects(@NotNull CatalogueRedirectKind kind) {
    return List.copyOf(
        switch (kind) {
          case ITEM -> items.findPairs();
          case MANUFACTURER -> manufacturers.findPairs();
          case SHIP_TYPE -> shipTypes.findPairs();
          case MATERIAL -> materials.findPairs();
          case STARMAP_OBJECT -> starmapObjects.findPairs();
        });
  }
}
