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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import tools.jackson.databind.node.ObjectNode;

/**
 * Catalogues and rows the P4K sweep tests share: a kind's records replaced by copies of one fixture
 * record under chosen GUIDs, and P4K-known rows holding GUIDs, so a test controls exactly which
 * rows the P4K knows and which the catalogue lists.
 *
 * @param items the item repository
 * @param ships the ship-type repository
 */
record P4kSweepFixtures(@NotNull GameItemRepository items, @NotNull ShipTypeRepository ships) {

  /** The class-name prefix of every sweep record. */
  private static final String SWEEP_CLASS = "TEST_SWEEP_";

  /** The English-name prefix of every listed sweep record. */
  private static final String SWEEP_NAME = "Sweep ";

  /**
   * Makes fresh GUIDs.
   *
   * @param count how many
   * @return the GUIDs
   */
  @NotNull
  static List<UUID> guids(int count) {
    return IntStream.range(0, count).mapToObj(_ -> UUID.randomUUID()).toList();
  }

  /**
   * Replaces the fixture's items with copies of one of them, one per GUID, each under a class name
   * and a name of its own. The stat rows of the replaced items stay, so no stat dataset is empty.
   *
   * @param root the catalogue tree
   * @param template the GUID of the fixture item to copy
   * @param listed the GUIDs the catalogue lists
   */
  static void listOnlyItems(
      @NotNull ObjectNode root, @NotNull UUID template, @NotNull List<UUID> listed) {
    for (UUID guid : listed) {
      P4kReducedRecords.copyItem(root, template, guid, SWEEP_CLASS + guid);
      P4kReducedRecords.itemName(root, guid, SWEEP_NAME + guid);
    }
    for (UUID guid : P4kReducedRecords.keys(root, P4kReducedRecords.ITEMS, "guid")) {
      if (!listed.contains(guid)) {
        P4kReducedRecords.unlistItem(root, guid);
      }
    }
  }

  /**
   * Replaces the fixture's ships with copies of one of them, one per GUID, each under a class name
   * and a name of its own.
   *
   * @param root the catalogue tree
   * @param template the GUID of the fixture ship to copy
   * @param listed the GUIDs the catalogue lists
   */
  static void listOnlyShips(
      @NotNull ObjectNode root, @NotNull UUID template, @NotNull List<UUID> listed) {
    for (UUID guid : listed) {
      ObjectNode ship = P4kReducedRecords.copyShip(root, template, guid, SWEEP_CLASS + guid);
      P4kReducedRecords.translate(root, ship, "name", "en", SWEEP_NAME + guid);
    }
    for (UUID guid : P4kReducedRecords.keys(root, P4kReducedRecords.SHIPS, "guid")) {
      if (!listed.contains(guid)) {
        P4kReducedRecords.removeShip(root, guid);
      }
    }
  }

  /**
   * Replaces the fixture's commodities with copies of one of them, one per GUID, each under a class
   * name and a name of its own.
   *
   * @param root the catalogue tree
   * @param template the GUID of the fixture commodity to copy
   * @param listed the GUIDs the catalogue lists
   */
  static void listOnlyCommodities(
      @NotNull ObjectNode root, @NotNull UUID template, @NotNull List<UUID> listed) {
    for (UUID guid : listed) {
      ObjectNode presentation =
          P4kReducedRecords.copyCommodity(root, template, guid, SWEEP_CLASS + guid);
      P4kReducedRecords.translate(root, presentation, "name", "en", SWEEP_NAME + guid);
    }
    for (UUID guid : P4kReducedRecords.keys(root, P4kReducedRecords.COMMODITIES, "guid")) {
      if (!listed.contains(guid)) {
        P4kReducedRecords.removeCommodity(root, guid);
      }
    }
  }

  /**
   * Saves items the P4K knows under the given GUIDs.
   *
   * @param guids the GUIDs
   * @return the saved items
   */
  @NotNull
  List<GameItem> knownItems(@NotNull List<UUID> guids) {
    return guids.stream().map(this::knownItem).toList();
  }

  /**
   * Saves an item the P4K knows.
   *
   * @param guid its GUID
   * @return the saved item
   */
  @NotNull
  GameItem knownItem(@NotNull UUID guid) {
    GameItem item = new GameItem();
    item.setName("Known item " + guid);
    item.setClassName(SWEEP_CLASS + guid);
    item.setP4kUuid(guid);
    return items.save(item);
  }

  /**
   * Saves ships the P4K knows under the given GUIDs.
   *
   * @param guids the GUIDs
   * @return the saved ships
   */
  @NotNull
  List<ShipType> knownShips(@NotNull List<UUID> guids) {
    return guids.stream().map(this::knownShip).toList();
  }

  /**
   * Saves a ship the P4K knows.
   *
   * @param guid its GUID
   * @return the saved ship
   */
  @NotNull
  ShipType knownShip(@NotNull UUID guid) {
    ShipType ship = new ShipType();
    ship.setName("Known ship " + guid);
    ship.setClassName(SWEEP_CLASS + guid);
    ship.setP4kUuid(guid);
    return ships.save(ship);
  }
}
