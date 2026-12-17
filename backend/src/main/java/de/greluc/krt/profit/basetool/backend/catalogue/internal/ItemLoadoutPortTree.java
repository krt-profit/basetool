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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ItemLoadoutOccupantDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ItemLoadoutPortDto;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Builds the member view of an item's stored port tree (REQ-P4K-101): siblings in game order, and
 * neither a port the game flags {@code invisible} nor one that takes no item type, nested ports
 * included, since neither can be fitted.
 */
final class ItemLoadoutPortTree {

  /** The flag of a port the game does not show. */
  static final String INVISIBLE = "invisible";

  /** The flag of a port whose item cannot be swapped. */
  static final String UNEDITABLE = "uneditable";

  private ItemLoadoutPortTree() {}

  /**
   * Builds the shown ports of one item's tree.
   *
   * @param ports the item's stored ports, in any order
   * @param occupantNames the names of the catalogue items the ports hold, by item id
   * @return the shown top-level ports with their shown nested ports
   */
  @NotNull
  static List<ItemLoadoutPortDto> of(
      @NotNull List<GameItemLoadoutPort> ports, @NotNull Map<UUID, String> occupantNames) {
    Map<UUID, List<GameItemLoadoutPort>> children = new HashMap<>();
    List<GameItemLoadoutPort> roots = new ArrayList<>();
    for (GameItemLoadoutPort port : ports) {
      UUID parentId = port.getParentId();
      if (parentId == null) {
        roots.add(port);
      } else {
        children.computeIfAbsent(parentId, _ -> new ArrayList<>()).add(port);
      }
    }
    return level(roots, children, occupantNames);
  }

  /**
   * Builds the shown ports among siblings.
   *
   * @param siblings the stored siblings
   * @param children the stored ports by parent
   * @param occupantNames the occupant names by item id
   * @return the shown siblings in game order
   */
  @NotNull
  private static List<ItemLoadoutPortDto> level(
      @NotNull List<GameItemLoadoutPort> siblings,
      @NotNull Map<UUID, List<GameItemLoadoutPort>> children,
      @NotNull Map<UUID, String> occupantNames) {
    return siblings.stream()
        .filter(ItemLoadoutPortTree::shown)
        .sorted(Comparator.comparingInt(GameItemLoadoutPort::getPosition))
        .map(port ->
            new ItemLoadoutPortDto(
                port.getName(),
                port.getDisplayNameEn(),
                port.getDisplayNameDe(),
                port.getMinSize(),
                port.getMaxSize(),
                port.getTypes(),
                port.getFlags().contains(UNEDITABLE),
                occupant(port, occupantNames),
                level(children.getOrDefault(port.getId(), List.of()), children, occupantNames)))
        .toList();
  }

  /**
   * Returns whether members see a port.
   *
   * @param port the stored port
   * @return {@code true} unless the port is invisible or takes no item type
   */
  private static boolean shown(@NotNull GameItemLoadoutPort port) {
    return !port.getFlags().contains(INVISIBLE) && !port.getTypes().isEmpty();
  }

  /**
   * Returns the item a port holds from the factory.
   *
   * @param port the stored port
   * @param occupantNames the occupant names by item id
   * @return the occupant, or {@code null} when the port holds none
   */
  @Nullable
  private static ItemLoadoutOccupantDto occupant(
      @NotNull GameItemLoadoutPort port, @NotNull Map<UUID, String> occupantNames) {
    UUID gameUuid = port.getItemGuid();
    if (gameUuid == null) {
      return null;
    }
    UUID itemId = port.getGameItemId();
    String name = itemId == null ? null : occupantNames.get(itemId);
    return name == null
        ? new ItemLoadoutOccupantDto(gameUuid, null, null)
        : new ItemLoadoutOccupantDto(gameUuid, itemId, name);
  }
}
