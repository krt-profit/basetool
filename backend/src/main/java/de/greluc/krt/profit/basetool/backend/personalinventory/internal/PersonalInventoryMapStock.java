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

package de.greluc.krt.profit.basetool.backend.personalinventory.internal;

import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockCount;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockPage;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockRow;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockSection;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockSource;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockUnit;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Shows the caller's personal inventory at a place of the starmap (REQ-MAP-020). */
@Component
@RequiredArgsConstructor
class PersonalInventoryMapStock implements MapStockSource {

  private static final Sort BY_NAME =
      Sort.by(Sort.Order.asc("name").ignoreCase(), Sort.Order.asc("id"));

  private final PersonalInventoryItemService items;
  private final AuthHelperService authHelperService;

  @Override
  @NotNull
  public MapStockSection section() {
    return MapStockSection.OWN_INVENTORY;
  }

  @Override
  @NotNull
  @Transactional(readOnly = true)
  public MapStockPage read(@NotNull UUID placeId, @NotNull Pageable page) {
    Pageable byName = PageRequest.of(page.getPageNumber(), page.getPageSize(), BY_NAME);
    return authHelperService
        .currentUserId()
        .map(caller -> items.listOwn(caller, null, placeId, byName))
        .map(PersonalInventoryMapStock::pageOf)
        .orElse(MapStockPage.EMPTY);
  }

  @Override
  @NotNull
  @Unmodifiable
  @Transactional(readOnly = true)
  public List<MapStockCount> places() {
    return authHelperService.currentUserId().map(items::countByLocation).orElse(List.of());
  }

  @NotNull
  private static MapStockPage pageOf(@NotNull Page<PersonalInventoryItemResponse> found) {
    return MapStockPage.own(
        found.stream()
            .map(item ->
                MapStockRow.builder()
                    .name(item.name())
                    .amount(item.quantity().doubleValue())
                    .unit(MapStockUnit.PIECE)
                    .build())
            .toList(),
        found.getTotalElements());
  }
}
