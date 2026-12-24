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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * An immutable snapshot of the port trees and item facts some loadouts need, read by {@link
 * LoadoutCatalogueReader}, and the fit rule on it (REQ-P4K-103). It runs no query.
 */
public interface LoadoutCatalogue {

  /**
   * Returns the default loadout of a ship type.
   *
   * @param shipTypeId the ship type
   * @return its top-level ports in game order, empty when it has no tree or was not read
   */
  @NotNull
  @Unmodifiable
  List<LoadoutPort> shipPorts(@NotNull UUID shipTypeId);

  /**
   * Returns the default loadout of an item, the ports an item brings where it is mounted.
   *
   * @param itemId the item
   * @return its top-level ports in game order, empty when it has no tree or was not read
   */
  @NotNull
  @Unmodifiable
  List<LoadoutPort> itemPorts(@NotNull UUID itemId);

  /**
   * Tells whether the catalogue states the ports of an item. The export lists no tree for an item
   * without one, so no tree does not mean that the item has no ports.
   *
   * @param itemId the item
   * @return {@code false} when it has no tree or was not read
   */
  boolean statesItemPorts(@NotNull UUID itemId);

  /**
   * Returns the facts of an item.
   *
   * @param itemId the item
   * @return its facts, or {@code null} when the catalogue does not hold it or it was not read
   */
  @Nullable
  LoadoutItem item(@NotNull UUID itemId);

  /**
   * Returns what the catalogue states about a factory part that is no catalogue item.
   *
   * @param itemGuid the part's GUID in the game files
   * @return the part, or {@code null} when none is stored or it was not read
   */
  @Nullable
  LoadoutFactoryPart factoryPart(@NotNull UUID itemGuid);

  /**
   * Returns the paints of a ship type (REQ-P4K-041), retired ones included.
   *
   * @param shipTypeId the ship type
   * @return the paint items, empty when it has none or was not read
   */
  @NotNull
  @Unmodifiable
  Set<UUID> paints(@NotNull UUID shipTypeId);

  /**
   * Judges an item against a port of a ship or of an item mounted on it.
   *
   * @param shipTypeId the ship type the port sits on, whose vehicle tags count
   * @param port the port, of the ship type's tree or of a mounted item's
   * @param item the item
   * @return the verdict with every reason that holds
   */
  @NotNull
  LoadoutFit judge(@NotNull UUID shipTypeId, @NotNull LoadoutPort port, @NotNull LoadoutItem item);
}
