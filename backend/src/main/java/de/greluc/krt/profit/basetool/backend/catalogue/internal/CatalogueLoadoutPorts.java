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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueLoadoutPortFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutPort;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Turns stored port trees into the default-loadout facts of the catalogue exchange, each port with
 * its path from the tree's root and without its display names (REQ-CATX-013, REQ-CATX-025).
 */
final class CatalogueLoadoutPorts {

  /** The separator between the port names of a loadout port's path. */
  static final String PATH_SEPARATOR = "/";

  /** Non-instantiable holder of static helpers. */
  private CatalogueLoadoutPorts() {}

  /**
   * Groups the ports of every tree by the tree's owner, each port pathed from its root and with the
   * kind of slot a loadout offers it as.
   *
   * @param all every port of every tree
   * @param owner reads a port's owner id
   * @param tree builds one owner's tree
   * @param factoryPartTypes the item types of the factory parts by item id
   * @param <P> the port row's type
   * @return the ports ordered by path, by owner id
   */
  @NotNull
  static <P extends LoadoutPortColumns> Map<UUID, List<CatalogueLoadoutPortFacts>> byOwner(
      @NotNull List<P> all,
      @NotNull Function<P, UUID> owner,
      @NotNull Function<List<P>, List<LoadoutPort>> tree,
      @NotNull Map<UUID, String> factoryPartTypes) {
    Map<UUID, LoadoutPortColumns> byId = new HashMap<>();
    all.forEach(port -> byId.put(port.getId(), port));
    return all.stream()
        .collect(
            Collectors.groupingBy(
                owner,
                Collectors.collectingAndThen(
                    Collectors.toList(),
                    owned ->
                        treeFacts(
                            owned, byId, OfferedSlots.of(tree.apply(owned), factoryPartTypes)))));
  }

  /**
   * Maps the ports of one tree to their facts.
   *
   * @param owned the tree's ports
   * @param byId every port by id
   * @param slots the kind of each offered slot by path
   * @return the facts ordered by path
   */
  @NotNull
  private static List<CatalogueLoadoutPortFacts> treeFacts(
      @NotNull List<? extends LoadoutPortColumns> owned,
      @NotNull Map<UUID, LoadoutPortColumns> byId,
      @NotNull Map<String, LoadoutSlotKind> slots) {
    return owned.stream()
        .map(port -> {
          String path = pathOf(port, byId);
          return facts(port, path, slots.get(path));
        })
        .sorted(Comparator.comparing(CatalogueLoadoutPortFacts::path))
        .toList();
  }

  /**
   * Joins the port names from the tree's root down to a port.
   *
   * @param port the port
   * @param byId every port by id
   * @return the path
   */
  @NotNull
  private static String pathOf(
      @NotNull LoadoutPortColumns port, @NotNull Map<UUID, LoadoutPortColumns> byId) {
    List<String> names = new ArrayList<>();
    LoadoutPortColumns current = port;
    while (current != null) {
      names.addFirst(current.getName());
      UUID parentId = current.getParentId();
      current = parentId == null ? null : byId.get(parentId);
    }
    return String.join(PATH_SEPARATOR, names);
  }

  /**
   * Maps a port to its facts, leaving the display names behind; an unattested port is encrypted.
   *
   * @param port the port
   * @param path its path
   * @param slotKind the kind of slot a loadout offers it as, or {@code null}
   * @return the facts
   */
  @NotNull
  private static CatalogueLoadoutPortFacts facts(
      @NotNull LoadoutPortColumns port, @NotNull String path, @Nullable LoadoutSlotKind slotKind) {
    P4kValueOrigin origin = port.getP4kValueOrigin();
    return new CatalogueLoadoutPortFacts(
        path,
        port.getMinSize(),
        port.getMaxSize(),
        port.getTypes(),
        port.getFlags(),
        port.getGameItemId(),
        port.getItemGuid(),
        slotKind,
        origin == null ? P4kValueOrigin.ENCRYPTED : origin);
  }
}
