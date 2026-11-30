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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository.ExchangeLocationGuid;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLocationDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeOrgUnitDto;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The location and org unit of a hangar entry as the ship and loaner feeds name them (REQ-XCH-017,
 * REQ-XCH-018, REQ-XCH-058): the location with its UEX place and starmap GUID, the unit with its
 * id, name, shorthand and kind.
 */
@Component
@RequiredArgsConstructor
class ExchangeHangarRefs {

  private final LocationRepository locationRepository;

  /**
   * Reads the starmap GUIDs of the given locations in one query.
   *
   * @param locationIds the locations of a page's entries; {@code null} entries are skipped
   * @return the GUID by location id; a location without one is absent
   */
  @NotNull
  Map<UUID, UUID> guids(@NotNull Collection<UUID> locationIds) {
    Set<UUID> locations = locationIds.stream().filter(Objects::nonNull).collect(Collectors.toSet());
    if (locations.isEmpty()) {
      return Map.of();
    }
    return locationRepository.findExchangeGuids(locations).stream()
        .collect(
            Collectors.toMap(ExchangeLocationGuid::getLocationId, ExchangeLocationGuid::getGuid));
  }

  /**
   * Names an entry's location.
   *
   * @param name the location's name, or {@code null} when the entry has none
   * @param locationId the location's id, or {@code null}
   * @param uexCityId the UEX id of the location's city, or {@code null}
   * @param uexSpaceStationId the UEX id of the location's space station, or {@code null}
   * @param guids the starmap GUID by location id
   * @return the location reference, or {@code null} when the entry has no location
   */
  static @Nullable ExchangeLocationDto location(
      @Nullable String name,
      @Nullable UUID locationId,
      @Nullable Integer uexCityId,
      @Nullable Integer uexSpaceStationId,
      @NotNull Map<UUID, UUID> guids) {
    return name == null
        ? null
        : new ExchangeLocationDto(
            ExchangeNames.cut(name),
            ExchangeCatalogService.uex(uexCityId, uexSpaceStationId),
            locationId == null ? null : guids.get(locationId));
  }

  /**
   * Names an entry's org unit.
   *
   * @param unit the unit, or {@code null}
   * @return the unit with its id, name, shorthand and kind, or {@code null} when the entry has none
   */
  static @Nullable ExchangeOrgUnitDto orgUnit(@Nullable OrgUnit unit) {
    return unit == null
        ? null
        : new ExchangeOrgUnitDto(unit.getId(), unit.getName(), unit.getShorthand(), unit.getKind());
  }
}
