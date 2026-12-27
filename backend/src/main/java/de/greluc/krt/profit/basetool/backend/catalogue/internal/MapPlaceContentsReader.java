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

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapShopFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTerminalFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTerminalKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MapPlaceRepository.LinkedPlaceRow;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MapPlaceRepository.ShopRow;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MapPlaceRepository.StorageRow;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MapPlaceRepository.TerminalRow;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShopKind;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Reads what stands at starmap objects, at all of them or at one. A shop stands where its shown
 * terminal does. Without one it stands where the import puts it, and a shop the import puts nowhere
 * where its hidden terminal does (REQ-MAP-018).
 */
@Component
@RequiredArgsConstructor
class MapPlaceContentsReader {

  private final MapPlaceRepository places;
  private final TerminalPlaceObjects terminalPlaces;

  /**
   * Reads what stands at every object.
   *
   * @return the contents of all objects
   */
  @NotNull
  MapPlaceContents all() {
    return contentsOf(
        places.findLinkedPlaces(),
        places.findShownTerminals(),
        places.findShownShops(),
        terminalPlaces.byTerminal(),
        places.findStoragePlaces().stream());
  }

  /**
   * Reads what stands at one object.
   *
   * @param objectId the object
   * @param lineIds the object and its ancestors, whose linked UEX places are read too
   * @return the contents of the object as {@link #all()} has them, and the ancestors' linked places
   */
  @NotNull
  MapPlaceContents at(@NotNull UUID objectId, @NotNull Collection<UUID> lineIds) {
    Map<UUID, UUID> placeByTerminal = new HashMap<>(terminalPlaces.at(objectId));
    List<ShopRow> shops = places.findShownShopsOf(objectId, placeByTerminal.keySet());
    Set<UUID> elsewhere =
        shops.stream()
            .map(ShopRow::getTerminalId)
            .filter(Objects::nonNull)
            .filter(terminal -> !placeByTerminal.containsKey(terminal))
            .collect(Collectors.toSet());
    placeByTerminal.putAll(terminalPlaces.of(elsewhere));
    return contentsOf(
        places.findLinkedPlacesOf(lineIds),
        places.findShownTerminalsAmong(placeByTerminal.keySet()),
        shops,
        placeByTerminal,
        places.findStoragePlace(objectId).stream());
  }

  /**
   * Reads where some terminals and shops stand.
   *
   * @param terminalIds the terminals
   * @param shopIds the shops
   * @return the shown ones, and the shown terminals of the shops, by object
   */
  @NotNull
  MapPlaceContents among(@NotNull Collection<UUID> terminalIds, @NotNull Collection<UUID> shopIds) {
    List<ShopRow> shops = shopIds.isEmpty() ? List.of() : places.findShownShopsAmong(shopIds);
    Set<UUID> terminals = new HashSet<>(terminalIds);
    shops.stream().map(ShopRow::getTerminalId).filter(Objects::nonNull).forEach(terminals::add);
    return contentsOf(
        List.of(),
        terminals.isEmpty() ? List.of() : places.findShownTerminalsAmong(terminals),
        shops,
        terminalPlaces.of(terminals),
        Stream.empty());
  }

  @NotNull
  private static MapPlaceContents contentsOf(
      @NotNull List<LinkedPlaceRow> linked,
      @NotNull List<TerminalRow> terminals,
      @NotNull List<ShopRow> shops,
      @NotNull Map<UUID, UUID> placeByTerminal,
      @NotNull Stream<StorageRow> storage) {
    Set<UUID> shown = terminals.stream().map(TerminalRow::getId).collect(Collectors.toSet());
    return new MapPlaceContents(
        linked.stream().collect(Collectors.groupingBy(LinkedPlaceRow::getObjectId)),
        terminals.stream()
            .filter(terminal -> placeByTerminal.containsKey(terminal.getId()))
            .collect(
                Collectors.groupingBy(
                    terminal -> placeByTerminal.get(terminal.getId()),
                    Collectors.mapping(MapPlaceContentsReader::terminalOf, Collectors.toList()))),
        shopsByPlace(shops, shown, placeByTerminal),
        storage.collect(Collectors.toMap(StorageRow::getId, StorageRow::getName)));
  }

  @NotNull
  private static Map<UUID, List<MapShopFacts>> shopsByPlace(
      @NotNull List<ShopRow> shops,
      @NotNull Set<UUID> shownTerminals,
      @NotNull Map<UUID, UUID> placeByTerminal) {
    Map<UUID, List<MapShopFacts>> byPlace = new HashMap<>();
    for (ShopRow shop : shops) {
      UUID terminal = shop.getTerminalId();
      UUID atTerminal = terminal == null ? null : placeByTerminal.get(terminal);
      UUID place =
          atTerminal != null && (shop.getObjectId() == null || shownTerminals.contains(terminal))
              ? atTerminal
              : shop.getObjectId();
      if (place != null) {
        byPlace.computeIfAbsent(place, _ -> new ArrayList<>()).add(shopOf(shop));
      }
    }
    return byPlace;
  }

  @NotNull
  private static MapTerminalFacts terminalOf(@NotNull TerminalRow terminal) {
    return new MapTerminalFacts(
        terminal.getId(),
        terminal.getName(),
        terminal.getCode(),
        MapTerminalKind.of(terminal.getType()));
  }

  @NotNull
  private static MapShopFacts shopOf(@NotNull ShopRow shop) {
    return new MapShopFacts(
        shop.getId(),
        ShopNames.shown(shop.getTerminalName(), shop.getGameName(), shop.getPlaceName()),
        shop.getGameName(),
        nameOf(shop.getKind()),
        shop.getTerminalId());
  }

  @Nullable
  private static String nameOf(@Nullable P4kShopKind kind) {
    return kind == null ? null : kind.name();
  }
}
