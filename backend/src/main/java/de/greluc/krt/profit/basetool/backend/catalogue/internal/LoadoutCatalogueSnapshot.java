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
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFactoryPart;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFit;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutPort;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.LoadoutFitRule.VehicleTags;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The trees and facts {@link LoadoutCatalogueService} read.
 *
 * @param shipTrees the ship types' trees by ship type
 * @param itemTrees the items' trees by item
 * @param items the items' facts by item
 * @param factoryParts the factory parts that are no items, by GUID
 * @param vehicleTags the vehicle tags by ship type, without a ship type whose tags are not stated
 * @param paints the paint items by ship type
 */
record LoadoutCatalogueSnapshot(
    @NotNull @Unmodifiable Map<UUID, List<LoadoutPort>> shipTrees,
    @NotNull @Unmodifiable Map<UUID, List<LoadoutPort>> itemTrees,
    @NotNull @Unmodifiable Map<UUID, LoadoutItem> items,
    @NotNull @Unmodifiable Map<UUID, LoadoutFactoryPart> factoryParts,
    @NotNull @Unmodifiable Map<UUID, VehicleTags> vehicleTags,
    @NotNull @Unmodifiable Map<UUID, Set<UUID>> paints)
    implements LoadoutCatalogue {

  /**
   * Copies the maps.
   *
   * @param shipTrees the ship types' trees
   * @param itemTrees the items' trees
   * @param items the items' facts
   * @param factoryParts the factory parts that are no items
   * @param vehicleTags the vehicle tags
   * @param paints the paint items
   */
  LoadoutCatalogueSnapshot {
    shipTrees = Map.copyOf(shipTrees);
    itemTrees = Map.copyOf(itemTrees);
    items = Map.copyOf(items);
    factoryParts = Map.copyOf(factoryParts);
    vehicleTags = Map.copyOf(vehicleTags);
    paints = Map.copyOf(paints);
  }

  @Override
  public @NotNull @Unmodifiable List<LoadoutPort> shipPorts(@NotNull UUID shipTypeId) {
    return shipTrees.getOrDefault(shipTypeId, List.of());
  }

  @Override
  public @NotNull @Unmodifiable List<LoadoutPort> itemPorts(@NotNull UUID itemId) {
    return itemTrees.getOrDefault(itemId, List.of());
  }

  @Override
  public boolean statesItemPorts(@NotNull UUID itemId) {
    return itemTrees.containsKey(itemId);
  }

  @Override
  public @Nullable LoadoutItem item(@NotNull UUID itemId) {
    return items.get(itemId);
  }

  @Override
  public @Nullable LoadoutFactoryPart factoryPart(@NotNull UUID itemGuid) {
    return factoryParts.get(itemGuid);
  }

  @Override
  public @NotNull @Unmodifiable Set<UUID> paints(@NotNull UUID shipTypeId) {
    return paints.getOrDefault(shipTypeId, Set.of());
  }

  @Override
  public @NotNull LoadoutFit judge(
      @NotNull UUID shipTypeId, @NotNull LoadoutPort port, @NotNull LoadoutItem item) {
    return LoadoutFitRule.of(port, vehicleTags.get(shipTypeId)).judge(item);
  }
}
