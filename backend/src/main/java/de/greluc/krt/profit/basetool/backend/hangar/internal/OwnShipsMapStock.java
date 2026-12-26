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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockCount;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockPage;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockRow;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockSection;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockSource;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Shows the caller's own ships and shown loaners at a place of the starmap, as „Meine Schiffe"
 * lists them. No other member's ship reaches the map, for an officer or admin neither
 * (REQ-MAP-020).
 */
@Component
@RequiredArgsConstructor
class OwnShipsMapStock implements MapStockSource {

  private final HangarService hangarService;
  private final AuthHelperService authHelperService;

  @Override
  @NotNull
  public MapStockSection section() {
    return MapStockSection.OWN_SHIPS;
  }

  @Override
  @NotNull
  @Transactional(readOnly = true)
  public MapStockPage read(@NotNull UUID placeId, @NotNull Pageable page) {
    OwnShipFilter there = new OwnShipFilter(null, null, null, null, null, placeId);
    return authHelperService
        .currentUserId()
        .map(caller -> hangarService.getMyShipsFiltered(caller, there, page))
        .map(OwnShipsMapStock::pageOf)
        .orElse(MapStockPage.EMPTY);
  }

  @Override
  @NotNull
  @Unmodifiable
  @Transactional(readOnly = true)
  public List<MapStockCount> places() {
    return authHelperService
        .currentUserId()
        .map(hangarService::countMyShipsByLocation)
        .orElse(List.of());
  }

  @NotNull
  private static MapStockPage pageOf(@NotNull Page<Ship> ships) {
    return MapStockPage.own(
        ships.stream().map(OwnShipsMapStock::row).toList(), ships.getTotalElements());
  }

  @NotNull
  private static MapStockRow row(@NotNull Ship ship) {
    ShipType type = ship.getShipType();
    Manufacturer maker = type.getManufacturer();
    return MapStockRow.builder()
        .name(type.getName())
        .nameDe(type.getNameDe())
        .detail(maker == null ? null : maker.getName())
        .build();
  }
}
