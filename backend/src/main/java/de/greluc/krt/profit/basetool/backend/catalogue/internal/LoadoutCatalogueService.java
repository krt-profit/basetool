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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFactoryPart;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutPort;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.LoadoutFitRule.VehicleTags;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads the trees and items of loadouts with one query each (REQ-P4K-103). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class LoadoutCatalogueService implements LoadoutCatalogueReader {

  private final ShipTypeRepository shipTypes;
  private final ShipTypeLoadoutPortRepository shipPorts;
  private final GameItemLoadoutPortRepository itemPorts;
  private final LoadoutItemRepository items;
  private final ShipTypePaintRepository shipPaints;
  private final LoadoutFactoryPartRepository factoryParts;

  @Override
  public @NotNull LoadoutCatalogue read(
      @NotNull Collection<UUID> shipTypeIds, @NotNull Collection<UUID> itemIds) {
    Set<UUID> ships = Set.copyOf(shipTypeIds);
    Set<UUID> named = Set.copyOf(itemIds);
    List<ShipTypeLoadoutPort> storedShipPorts =
        ships.isEmpty() ? List.of() : shipPorts.findByShipTypeIdIn(ships);
    List<GameItemLoadoutPort> storedItemPorts =
        named.isEmpty() ? List.of() : itemPorts.findByOwnerItemIdIn(named);
    return new LoadoutCatalogueSnapshot(
        trees(storedShipPorts, ShipTypeLoadoutPort::getShipTypeId, LoadoutPortForest::ofShip),
        trees(storedItemPorts, GameItemLoadoutPort::getOwnerItemId, LoadoutPortForest::ofItem),
        facts(named, storedShipPorts, storedItemPorts),
        factoryParts(storedShipPorts, storedItemPorts),
        vehicleTags(ships),
        shipPaints.findByShipTypeIdIn(ships).stream()
            .collect(
                Collectors.groupingBy(
                    ShipTypePaint::getShipTypeId,
                    Collectors.mapping(
                        ShipTypePaint::getGameItemId, Collectors.toUnmodifiableSet()))));
  }

  /**
   * Builds the trees of some owners.
   *
   * @param ports the stored ports of all owners
   * @param owner returns a port's owner
   * @param tree builds one owner's tree
   * @param <P> the stored port type
   * @return the trees by owner
   */
  @NotNull
  private static <P extends LoadoutPortColumns> Map<UUID, List<LoadoutPort>> trees(
      @NotNull List<P> ports,
      @NotNull Function<P, UUID> owner,
      @NotNull Function<List<P>, List<LoadoutPort>> tree) {
    return ports.stream()
        .collect(
            Collectors.groupingBy(owner, Collectors.collectingAndThen(Collectors.toList(), tree)));
  }

  /**
   * Reads the facts of the named items and of every item the ports hold.
   *
   * @param named the items a loadout names
   * @param shipPorts the ship types' stored ports
   * @param itemPorts the items' stored ports
   * @return the facts by item
   */
  @NotNull
  private Map<UUID, LoadoutItem> facts(
      @NotNull Set<UUID> named,
      @NotNull List<ShipTypeLoadoutPort> shipPorts,
      @NotNull List<GameItemLoadoutPort> itemPorts) {
    Set<UUID> wanted = new HashSet<>(named);
    for (LoadoutPortColumns port :
        Stream.<LoadoutPortColumns>concat(shipPorts.stream(), itemPorts.stream()).toList()) {
      if (port.getGameItemId() != null) {
        wanted.add(port.getGameItemId());
      }
    }
    if (wanted.isEmpty()) {
      return Map.of();
    }
    return items.findItems(wanted).stream()
        .map(LoadoutItemRow::item)
        .collect(Collectors.toMap(LoadoutItem::id, Function.identity()));
  }

  /**
   * Reads what is stated about the factory parts of some ports that are no catalogue items.
   *
   * @param shipPorts the ship types' stored ports
   * @param itemPorts the items' stored ports
   * @return the parts by GUID
   */
  @NotNull
  private Map<UUID, LoadoutFactoryPart> factoryParts(
      @NotNull List<ShipTypeLoadoutPort> shipPorts, @NotNull List<GameItemLoadoutPort> itemPorts) {
    Set<UUID> guids =
        Stream.<LoadoutPortColumns>concat(shipPorts.stream(), itemPorts.stream())
            .filter(port -> port.getGameItemId() == null && port.getItemGuid() != null)
            .map(LoadoutPortColumns::getItemGuid)
            .collect(Collectors.toUnmodifiableSet());
    return guids.isEmpty()
        ? Map.of()
        : factoryParts.findParts(guids).stream()
            .collect(Collectors.toMap(LoadoutFactoryPart::guid, Function.identity()));
  }

  /**
   * Reads the vehicle tags of some ship types.
   *
   * @param shipTypeIds the ship types
   * @return the tags by ship type, without a ship type whose tags the catalogue has not stated
   */
  @NotNull
  private Map<UUID, VehicleTags> vehicleTags(@NotNull Set<UUID> shipTypeIds) {
    Map<UUID, VehicleTags> tags = new HashMap<>();
    for (ShipType ship : shipTypes.findAllById(shipTypeIds)) {
      VehicleTags own = VehicleTags.of(ship);
      if (own != null) {
        tags.put(ship.getId(), own);
      }
    }
    return tags;
  }
}
