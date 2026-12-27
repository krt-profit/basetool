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

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** Adds items to a catalogue whose own loadout mounts parts no player gets on their own. */
final class P4kItemsWithParts {

  /** The ship port that is copied as the item's port. */
  private static final String COPIED_PORT = "hardpoint_cooler_left";

  private P4kItemsWithParts() {}

  /**
   * Adds an item a player gets.
   *
   * @param root the envelope
   * @param guid its GUID, which also names it
   * @param type its type
   * @param size its size
   */
  static void playerItem(
      @NotNull ObjectNode root, @NotNull UUID guid, @NotNull String type, int size) {
    P4kReducedRecords.copyItem(root, P4kTestCatalogues.SHIELD, guid, "Item_" + guid);
    P4kReducedRecords.itemName(root, guid, "Item " + guid);
    ObjectNode attachment = P4kReducedRecords.attachment(root, guid);
    ((ObjectNode) attachment.get("itemType")).put("value", type);
    ((ObjectNode) attachment.get("size").get("value")).put("value", size);
  }

  /**
   * Adds a part no player gets, which the import creates no item for.
   *
   * @param root the envelope
   * @param guid its GUID
   * @param type its type
   */
  static void part(@NotNull ObjectNode root, @NotNull UUID guid, @NotNull String type) {
    playerItem(root, guid, type, 1);
    ((ObjectNode) P4kReducedRecords.item(root, guid).get("playability")).put("value", "special");
  }

  /**
   * Gives an item a loadout of its own whose ports sit below each other.
   *
   * @param root the envelope
   * @param item the item's GUID
   * @param chain the parts from the item's port down
   */
  static void mounting(@NotNull ObjectNode root, @NotNull UUID item, @NotNull List<UUID> chain) {
    ObjectNode loadout =
        P4kReducedRecords.copy(
                root,
                P4kReducedRecords.LOADOUTS,
                "entityGuid",
                P4kTestCatalogues.PLAYER_SHIP.toString(),
                item.toString())
            .put("entityKind", "item");
    ObjectNode copied = P4kReducedRecords.port(loadout, COPIED_PORT).deepCopy();
    ArrayNode ports = P4kReducedRecords.ports(loadout);
    for (UUID part : chain) {
      ObjectNode port = copied.deepCopy().put("itemGuid", part.toString());
      ports.removeAll();
      ports.add(port);
      ports = port.putArray("ports");
    }
  }

  /**
   * Lets a port take items of one type.
   *
   * @param port the port
   * @param type the type
   */
  static void takes(@NotNull ObjectNode port, @NotNull String type) {
    ArrayNode types = (ArrayNode) P4kReducedRecords.value(port.get("types"));
    ObjectNode first = (ObjectNode) P4kReducedRecords.value(types.get(0));
    ((ObjectNode) first.get("type")).put("value", type);
  }
}
