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
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutPort;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPortEditability;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPortVisibility;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Turns the stored ports of one loadout tree, an item's or a ship type's, into {@link LoadoutPort}s
 * and walks them (REQ-P4K-101, REQ-P4K-103): siblings in game order, each port with its path, the
 * port names from the tree's owner down joined with {@code /}.
 */
final class LoadoutPortForest {

  /** The flag of a port the game does not show. */
  private static final String INVISIBLE = "invisible";

  /** The flag of a port whose item cannot be swapped. */
  private static final String UNEDITABLE = "uneditable";

  private LoadoutPortForest() {}

  /**
   * Builds the view of one port from its nested ports' views.
   *
   * @param <V> the view type
   */
  @FunctionalInterface
  interface PortView<V> {

    /**
     * Builds the view of one port.
     *
     * @param port the port
     * @param path its path from the tree's owner
     * @param nested the views of its shown nested ports in game order
     * @return the port's view
     */
    @NotNull
    V of(@NotNull LoadoutPort port, @NotNull String path, @NotNull List<V> nested);
  }

  /**
   * Builds a ship type's tree, whose top-level ports are the vehicle's own.
   *
   * @param ports the stored ports of one ship type, in any order
   * @return the top-level ports in game order
   */
  @NotNull
  static List<LoadoutPort> ofShip(@NotNull Collection<ShipTypeLoadoutPort> ports) {
    return Levels.of(ports, true).tree();
  }

  /**
   * Builds an item's tree, whose top-level ports are ports of a mounted item.
   *
   * @param ports the stored ports of one item, in any order
   * @return the top-level ports in game order
   */
  @NotNull
  static List<LoadoutPort> ofItem(@NotNull Collection<GameItemLoadoutPort> ports) {
    return Levels.of(ports, false).tree();
  }

  /**
   * Builds the view of a tree; a port that is left out takes its nested ports with it.
   *
   * @param ports the top-level ports
   * @param shown tells which ports the view shows
   * @param view builds one port's view
   * @param <V> the view type
   * @return the shown top-level ports with their shown nested ports, in game order
   */
  @NotNull
  static <V> List<V> view(
      @NotNull List<LoadoutPort> ports,
      @NotNull Predicate<LoadoutPort> shown,
      @NotNull PortView<V> view) {
    return level(ports, null, shown, view);
  }

  /**
   * Finds the ports of a path, comparing the names ignoring case; hidden ports are found as well.
   *
   * @param ports the top-level ports
   * @param path the port names from the tree's owner down, joined with {@code /}
   * @return the ports with that path in game order, more than one when they share it
   */
  @NotNull
  static List<LoadoutPort> at(@NotNull List<LoadoutPort> ports, @NotNull String path) {
    List<LoadoutPort> found = new ArrayList<>();
    collect(ports, null, path, found);
    return found;
  }

  /**
   * Returns the item a port holds from the factory.
   *
   * @param port the port
   * @param occupantNames the names of the catalogue items the tree's ports hold, by item id
   * @return the occupant, or {@code null} when the port holds none
   */
  @Nullable
  static ItemLoadoutOccupantDto occupant(
      @NotNull LoadoutPort port, @NotNull Map<UUID, String> occupantNames) {
    UUID gameUuid = port.itemGuid();
    if (gameUuid == null) {
      return null;
    }
    UUID itemId = port.itemId();
    String name = itemId == null ? null : occupantNames.get(itemId);
    return name == null
        ? new ItemLoadoutOccupantDto(gameUuid, null, null)
        : new ItemLoadoutOccupantDto(gameUuid, itemId, name);
  }

  /**
   * Builds the views of the shown ports among siblings.
   *
   * @param siblings the siblings in game order
   * @param parentPath the parent's path, or {@code null} for the top level
   * @param shown tells which ports the view shows
   * @param view builds one port's view
   * @param <V> the view type
   * @return the shown siblings' views in game order
   */
  @NotNull
  private static <V> List<V> level(
      @NotNull List<LoadoutPort> siblings,
      @Nullable String parentPath,
      @NotNull Predicate<LoadoutPort> shown,
      @NotNull PortView<V> view) {
    List<V> views = new ArrayList<>();
    for (LoadoutPort port : siblings) {
      if (shown.test(port)) {
        String path = port.path(parentPath);
        views.add(view.of(port, path, level(port.ports(), path, shown, view)));
      }
    }
    return views;
  }

  /**
   * Collects the ports of a path among siblings and their nested ports.
   *
   * @param siblings the siblings in game order
   * @param parentPath the parent's path, or {@code null} for the top level
   * @param path the path sought
   * @param found takes the ports with that path
   */
  private static void collect(
      @NotNull List<LoadoutPort> siblings,
      @Nullable String parentPath,
      @NotNull String path,
      @NotNull List<LoadoutPort> found) {
    for (LoadoutPort port : siblings) {
      String own = port.path(parentPath);
      if (own.equalsIgnoreCase(path)) {
        found.add(port);
      }
      collect(port.ports(), own, path, found);
    }
  }

  /**
   * Tells whether the game keeps a player from swapping a port's item.
   *
   * @param port the stored port
   * @return {@code true} when its item cannot be swapped
   */
  private static boolean fixed(@NotNull LoadoutPortColumns port) {
    P4kPortEditability stated = port.getMountEditability();
    return stated == null
        ? flagged(port, UNEDITABLE)
        : stated == P4kPortEditability.UNEDITABLE || stated == P4kPortEditability.CONFLICTING;
  }

  /**
   * Tells whether the game does not show a port.
   *
   * @param port the stored port
   * @return {@code true} when the port is hidden
   */
  private static boolean hidden(@NotNull LoadoutPortColumns port) {
    P4kPortVisibility stated = port.getVisibility();
    return stated == null ? flagged(port, INVISIBLE) : stated == P4kPortVisibility.INVISIBLE;
  }

  /**
   * Tells whether a port carries a flag, ignoring case.
   *
   * @param port the stored port
   * @param flag the flag
   * @return {@code true} when it does
   */
  private static boolean flagged(@NotNull LoadoutPortColumns port, @NotNull String flag) {
    return port.getFlags().stream().anyMatch(flag::equalsIgnoreCase);
  }

  /**
   * Turns a path into the form two spellings of the same path share.
   *
   * @param path the path
   * @return the path in lower case
   */
  @NotNull
  private static String key(@NotNull String path) {
    return path.toLowerCase(Locale.ROOT);
  }

  /**
   * The stored ports of one tree by parent.
   *
   * @param roots the top-level ports
   * @param children the nested ports by parent id
   * @param shipTree whether the tree is a ship type's
   */
  private record Levels(
      @NotNull List<LoadoutPortColumns> roots,
      @NotNull Map<UUID, List<LoadoutPortColumns>> children,
      boolean shipTree) {

    /**
     * Groups the ports of a tree by parent.
     *
     * @param ports the stored ports, in any order
     * @param shipTree whether the tree is a ship type's
     * @return the ports by parent
     */
    @NotNull
    static Levels of(@NotNull Collection<? extends LoadoutPortColumns> ports, boolean shipTree) {
      List<LoadoutPortColumns> roots = new ArrayList<>();
      Map<UUID, List<LoadoutPortColumns>> children = new HashMap<>();
      for (LoadoutPortColumns port : ports) {
        UUID parentId = port.getParentId();
        if (parentId == null) {
          roots.add(port);
        } else {
          children.computeIfAbsent(parentId, _ -> new ArrayList<>()).add(port);
        }
      }
      return new Levels(roots, children, shipTree);
    }

    /**
     * Builds the tree.
     *
     * @return the top-level ports in game order
     */
    @NotNull
    List<LoadoutPort> tree() {
      Map<String, Integer> uses = new HashMap<>();
      countPaths(roots, null, uses);
      return siblings(roots, null, uses);
    }

    /**
     * Counts how many ports have each path.
     *
     * @param siblings the stored siblings
     * @param parentPath the parent's path, or {@code null} for the top level
     * @param uses takes the number of ports by path in lower case
     */
    private void countPaths(
        @NotNull List<LoadoutPortColumns> siblings,
        @Nullable String parentPath,
        @NotNull Map<String, Integer> uses) {
      for (LoadoutPortColumns port : siblings) {
        String path = LoadoutPort.joined(parentPath, port.getName());
        uses.merge(key(path), 1, Integer::sum);
        countPaths(children.getOrDefault(port.getId(), List.of()), path, uses);
      }
    }

    /**
     * Builds some siblings with their nested ports.
     *
     * @param siblings the stored siblings, in any order
     * @param parentPath the parent's path, or {@code null} for the top level
     * @param uses the number of ports by path in lower case
     * @return the siblings in game order
     */
    @NotNull
    private List<LoadoutPort> siblings(
        @NotNull List<LoadoutPortColumns> siblings,
        @Nullable String parentPath,
        @NotNull Map<String, Integer> uses) {
      if (siblings.isEmpty()) {
        return List.of();
      }
      return siblings.stream()
          .sorted(Comparator.comparingInt(LoadoutPortColumns::getPosition))
          .map(port -> port(port, parentPath, uses))
          .toList();
    }

    /**
     * Builds one port with its nested ports.
     *
     * @param port the stored port
     * @param parentPath the parent's path, or {@code null} for a top-level port
     * @param uses the number of ports by path in lower case
     * @return the port
     */
    @NotNull
    private LoadoutPort port(
        @NotNull LoadoutPortColumns port,
        @Nullable String parentPath,
        @NotNull Map<String, Integer> uses) {
      String path = LoadoutPort.joined(parentPath, port.getName());
      return new LoadoutPort(
          port.getName(),
          port.getDisplayNameEn(),
          port.getDisplayNameDe(),
          port.getMinSize(),
          port.getMaxSize(),
          port.getTypes(),
          port.getPortTags(),
          port.getRequiredTags(),
          fixed(port),
          hidden(port),
          shipTree && parentPath == null,
          uses.getOrDefault(key(path), 0) > 1,
          port.getItemGuid(),
          port.isItemUnresolved(),
          port.getGameItemId(),
          port.getCargoPurpose(),
          siblings(children.getOrDefault(port.getId(), List.of()), path, uses));
    }
  }
}
