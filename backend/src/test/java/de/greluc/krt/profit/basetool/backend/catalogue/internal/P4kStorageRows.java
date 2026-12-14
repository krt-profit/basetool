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

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * Builds rows of the reduced catalogue's {@code placements.locationInventories} in the shape p4kx
 * 0.5.2 writes them (REQ-P4K-083), for the reduced fixture's two starmap objects.
 */
final class P4kStorageRows {

  /** The fixture's star of Pyro. */
  static final UUID PYRO_STAR = UUID.fromString("a14bec87-5801-4440-8ca8-35597487ac9a");

  /** The fixture's rest stop at Pyro V L2. */
  static final UUID REST_STOP = UUID.fromString("beaadc7f-9f3c-4a2d-8dd6-f56d57de1c60");

  private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

  /** Non-instantiable holder of static builders. */
  private P4kStorageRows() {}

  /**
   * Replaces the rows of {@code placements.locationInventories} in a reduced catalogue.
   *
   * @param root the reduced catalogue
   * @param rows the inventory rows
   * @return the root
   */
  @NotNull
  static ObjectNode withInventories(@NotNull ObjectNode root, @NotNull ObjectNode... rows) {
    ArrayNode target =
        (ArrayNode) root.get("catalog").get("placements").get("locationInventories").get("rows");
    target.removeAll();
    for (ObjectNode row : rows) {
      target.add(row);
    }
    return root;
  }

  /**
   * Builds one inventory row.
   *
   * @param slots the slots, from {@link #slot}
   * @param redirects the redirects, from {@link #redirect}
   * @return the row
   */
  @NotNull
  static ObjectNode inventory(@NotNull ArrayNode slots, @NotNull ArrayNode redirects) {
    ObjectNode row = NODES.objectNode();
    row.set("className", cell(NODES.stringNode("Test_landingZoneInventory")));
    row.set("locations", cell(slots));
    row.set("locationRedirects", cell(redirects));
    return row;
  }

  /**
   * Builds the slots of an inventory row.
   *
   * @param slots the slots
   * @return the array of slot cells
   */
  @NotNull
  static ArrayNode slots(@NotNull ObjectNode... slots) {
    ArrayNode array = NODES.arrayNode();
    for (ObjectNode slot : slots) {
      array.add(cell(slot));
    }
    return array;
  }

  /**
   * Builds one slot.
   *
   * @param location the registered object
   * @param visibleToPlayer the slot's flag, or {@code null} to leave it out
   * @param lawful the slot's flag, or {@code null} to leave it out
   * @param impoundLocation the slot's flag, or {@code null} to leave it out
   * @return the slot
   */
  @NotNull
  static ObjectNode slot(
      @NotNull UUID location,
      @Nullable Boolean visibleToPlayer,
      @Nullable Boolean lawful,
      @Nullable Boolean impoundLocation) {
    ObjectNode slot = NODES.objectNode();
    slot.set("location", link(location));
    flag(slot, "visibleToPlayer", visibleToPlayer);
    flag(slot, "lawful", lawful);
    flag(slot, "impoundLocation", impoundLocation);
    return slot;
  }

  /**
   * Builds the redirects of an inventory row.
   *
   * @param redirects the redirects
   * @return the array of redirect cells
   */
  @NotNull
  static ArrayNode redirects(@NotNull ObjectNode... redirects) {
    return slots(redirects);
  }

  /**
   * Builds one redirect.
   *
   * @param location the object whose storage is redirected
   * @param inventory the object whose storage it uses
   * @return the redirect
   */
  @NotNull
  static ObjectNode redirect(@NotNull UUID location, @NotNull UUID inventory) {
    ObjectNode redirect = NODES.objectNode();
    redirect.set("location", link(location));
    redirect.set("inventoryLocation", link(inventory));
    return redirect;
  }

  /**
   * Adds a boolean cell when the flag is stated.
   *
   * @param slot the slot
   * @param name the flag's field
   * @param value the flag, or {@code null} to leave it out
   */
  private static void flag(
      @NotNull ObjectNode slot, @NotNull String name, @Nullable Boolean value) {
    if (value != null) {
      slot.set(name, cell(NODES.booleanNode(value)));
    }
  }

  /**
   * Builds the record link cell of a starmap object.
   *
   * @param guid the object
   * @return the link cell
   */
  @NotNull
  private static ObjectNode link(@NotNull UUID guid) {
    ObjectNode target = NODES.objectNode();
    target.set("guid", cell(NODES.stringNode(guid.toString())));
    target.set("targetType", cell(NODES.stringNode("StarMapObject")));
    target.put("status", "present");
    return cell(target);
  }

  /**
   * Wraps a value into a present sourced cell.
   *
   * @param value the value
   * @return the cell
   */
  @NotNull
  private static ObjectNode cell(@NotNull JsonNode value) {
    ObjectNode cell = NODES.objectNode().put("state", "present");
    cell.set("value", value);
    cell.put("containsEncryptedSource", false);
    return cell;
  }
}
