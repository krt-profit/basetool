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
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Walks the stored ports of one loadout tree, an item's or a ship type's (REQ-P4K-101,
 * REQ-P4K-103): siblings in game order, each port with its path, the port names from the tree's
 * owner down joined with {@code /}. The member view leaves out a port the game flags {@code
 * invisible} and one that takes no item type, nested ports included, since neither can be fitted.
 */
final class LoadoutPortForest {

  /** The flag of a port the game does not show. */
  static final String INVISIBLE = "invisible";

  /** The flag of a port whose item cannot be swapped. */
  static final String UNEDITABLE = "uneditable";

  /** What joins the port names of a path. */
  private static final String PATH_SEPARATOR = "/";

  private LoadoutPortForest() {}

  /**
   * Builds the view of one port from its nested ports' views.
   *
   * @param <P> the stored port type
   * @param <V> the view type
   */
  @FunctionalInterface
  interface PortView<P extends LoadoutPortColumns, V> {

    /**
     * Builds the view of one port.
     *
     * @param port the stored port
     * @param path its path from the tree's owner
     * @param nested the views of its shown nested ports in game order
     * @return the port's view
     */
    @NotNull
    V of(@NotNull P port, @NotNull String path, @NotNull List<V> nested);
  }

  /**
   * Builds the member view of a tree.
   *
   * @param ports the stored ports of one tree, in any order
   * @param view builds one port's view
   * @param <P> the stored port type
   * @param <V> the view type
   * @return the shown top-level ports with their shown nested ports, in game order
   */
  @NotNull
  static <P extends LoadoutPortColumns, V> List<V> shown(
      @NotNull Collection<P> ports, @NotNull PortView<P, V> view) {
    Levels<P> levels = Levels.of(ports);
    return level(levels.roots(), null, levels, view);
  }

  /**
   * Finds a port by its path, comparing the names ignoring case; a hidden port is found as well.
   *
   * @param ports the stored ports of one tree, in any order
   * @param path the port names from the tree's owner down, joined with {@code /}
   * @param <P> the stored port type
   * @return the first port in game order with that path, if any
   */
  @NotNull
  static <P extends LoadoutPortColumns> Optional<P> find(
      @NotNull Collection<P> ports, @NotNull String path) {
    Levels<P> levels = Levels.of(ports);
    return findAmong(levels.roots(), null, levels, path);
  }

  /**
   * Returns the item a port holds from the factory.
   *
   * @param port the stored port
   * @param occupantNames the names of the catalogue items the tree's ports hold, by item id
   * @return the occupant, or {@code null} when the port holds none
   */
  @Nullable
  static ItemLoadoutOccupantDto occupant(
      @NotNull LoadoutPortColumns port, @NotNull Map<UUID, String> occupantNames) {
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

  /**
   * Tells whether the game marks a port {@code uneditable}.
   *
   * @param port the stored port
   * @return {@code true} when its item cannot be swapped
   */
  static boolean fixed(@NotNull LoadoutPortColumns port) {
    return port.getFlags().contains(UNEDITABLE);
  }

  /**
   * Builds the views of the shown ports among siblings.
   *
   * @param siblings the stored siblings
   * @param parentPath the parent's path, or {@code null} for the top level
   * @param levels the tree's ports by parent
   * @param view builds one port's view
   * @param <P> the stored port type
   * @param <V> the view type
   * @return the shown siblings' views in game order
   */
  @NotNull
  private static <P extends LoadoutPortColumns, V> List<V> level(
      @NotNull List<P> siblings,
      @Nullable String parentPath,
      @NotNull Levels<P> levels,
      @NotNull PortView<P, V> view) {
    List<V> views = new ArrayList<>();
    for (P port : ordered(siblings)) {
      if (port.getFlags().contains(INVISIBLE) || port.getTypes().isEmpty()) {
        continue;
      }
      String path = path(parentPath, port);
      views.add(view.of(port, path, level(levels.children(port), path, levels, view)));
    }
    return views;
  }

  /**
   * Finds a port by its path among siblings and their nested ports.
   *
   * @param siblings the stored siblings
   * @param parentPath the parent's path, or {@code null} for the top level
   * @param levels the tree's ports by parent
   * @param path the path sought
   * @param <P> the stored port type
   * @return the first port in game order with that path, if any
   */
  @NotNull
  private static <P extends LoadoutPortColumns> Optional<P> findAmong(
      @NotNull List<P> siblings,
      @Nullable String parentPath,
      @NotNull Levels<P> levels,
      @NotNull String path) {
    for (P port : ordered(siblings)) {
      String own = path(parentPath, port);
      if (own.equalsIgnoreCase(path)) {
        return Optional.of(port);
      }
      Optional<P> nested = findAmong(levels.children(port), own, levels, path);
      if (nested.isPresent()) {
        return nested;
      }
    }
    return Optional.empty();
  }

  /**
   * Orders siblings as the game lists them.
   *
   * @param siblings the stored siblings
   * @param <P> the stored port type
   * @return the siblings by position
   */
  @NotNull
  private static <P extends LoadoutPortColumns> List<P> ordered(@NotNull List<P> siblings) {
    return siblings.stream()
        .sorted(Comparator.comparingInt(LoadoutPortColumns::getPosition))
        .toList();
  }

  /**
   * Builds a port's path.
   *
   * @param parentPath the parent's path, or {@code null} for a top-level port
   * @param port the stored port
   * @return the parent's path and the port's name joined with {@code /}
   */
  @NotNull
  private static String path(@Nullable String parentPath, @NotNull LoadoutPortColumns port) {
    return parentPath == null ? port.getName() : parentPath + PATH_SEPARATOR + port.getName();
  }

  /**
   * The ports of one tree by parent.
   *
   * @param roots the top-level ports
   * @param children the nested ports by parent id
   * @param <P> the stored port type
   */
  private record Levels<P extends LoadoutPortColumns>(
      @NotNull List<P> roots, @NotNull Map<UUID, List<P>> children) {

    /**
     * Groups the ports of a tree by parent.
     *
     * @param ports the stored ports, in any order
     * @param <P> the stored port type
     * @return the ports by parent
     */
    @NotNull
    static <P extends LoadoutPortColumns> Levels<P> of(@NotNull Collection<P> ports) {
      List<P> roots = new ArrayList<>();
      Map<UUID, List<P>> children = new HashMap<>();
      for (P port : ports) {
        UUID parentId = port.getParentId();
        if (parentId == null) {
          roots.add(port);
        } else {
          children.computeIfAbsent(parentId, _ -> new ArrayList<>()).add(port);
        }
      }
      return new Levels<>(roots, children);
    }

    /**
     * Returns a port's nested ports.
     *
     * @param port the stored port
     * @return its nested ports in any order, empty when it has none
     */
    @NotNull
    List<P> children(@NotNull P port) {
      return children.getOrDefault(port.getId(), List.of());
    }
  }
}
