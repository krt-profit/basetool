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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueDisplayNameReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradePlace;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeReferenceReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeTerminal;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradePlaceDto;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Names the places of trade routes the way the exchange names places (REQ-TXCH-006). */
@Component
@RequiredArgsConstructor
class TradeRoutePlaces {

  private final CatalogueTradeReferenceReader references;
  private final CatalogueDisplayNameReader displayNames;

  /**
   * What is known of a place.
   *
   * @param place its UEX side, or {@code null} when UEX does not know it
   * @param starmapObjectId its starmap object, or {@code null} when it is linked to none
   */
  record Site(@Nullable CatalogueTradePlace place, @Nullable UUID starmapObjectId) {}

  /**
   * Names places.
   *
   * @param sites the places by any key
   * @param <K> the key
   * @return the named places by key; a place without any name is absent
   */
  @NotNull
  @Unmodifiable
  @Transactional(propagation = Propagation.MANDATORY)
  <K> Map<K, ExchangeTradePlaceDto> of(@NotNull Map<K, Site> sites) {
    Map<UUID, UUID> guids =
        references.starmapGuids(
            sites.values().stream()
                .map(Site::starmapObjectId)
                .filter(Objects::nonNull)
                .collect(Collectors.toUnmodifiableSet()));
    Map<UUID, String> starmapNames = displayNames.starmapNames(Set.copyOf(guids.values()));
    Map<K, ExchangeTradePlaceDto> named = new HashMap<>();
    sites.forEach((key, site) -> {
      UUID guid = site.starmapObjectId() == null ? null : guids.get(site.starmapObjectId());
      String starmapName = guid == null ? null : starmapNames.get(guid);
      String name = site.place() == null ? starmapName : site.place().name();
      if (name != null) {
        named.put(key, place(name, site.place(), guid, starmapName));
      }
    });
    return Map.copyOf(named);
  }

  /**
   * Names the places terminals stand at.
   *
   * @param starmapObjectIds the starmap object of each terminal's place by terminal id; a terminal
   *     without one maps to {@code null}
   * @param terminals the terminals' references by id
   * @return the places by terminal id
   */
  @NotNull
  @Unmodifiable
  @Transactional(propagation = Propagation.MANDATORY)
  Map<UUID, ExchangeTradePlaceDto> ofTerminals(
      @NotNull Map<UUID, UUID> starmapObjectIds,
      @NotNull Map<UUID, CatalogueTradeTerminal> terminals) {
    Map<UUID, Site> sites = new HashMap<>();
    for (UUID terminalId : new HashSet<>(starmapObjectIds.keySet())) {
      CatalogueTradeTerminal terminal = terminals.get(terminalId);
      sites.put(
          terminalId,
          new Site(terminal == null ? null : terminal.place(), starmapObjectIds.get(terminalId)));
    }
    return of(sites);
  }

  @NotNull
  private static ExchangeTradePlaceDto place(
      @NotNull String name,
      @Nullable CatalogueTradePlace place,
      @Nullable UUID guid,
      @Nullable String starmapName) {
    return new ExchangeTradePlaceDto(
        ExchangeNames.cut(name),
        place == null
            ? null
            : ExchangeCatalogService.uex(place.uexCityId(), place.uexSpaceStationId()),
        guid,
        starmapName == null ? null : ExchangeNames.cut(starmapName));
  }
}
