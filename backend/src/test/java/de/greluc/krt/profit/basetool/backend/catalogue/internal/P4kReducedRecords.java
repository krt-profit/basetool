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

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Finds, copies and varies the records of a reduced Basetool catalogue tree where the reduced
 * format keeps them.
 *
 * <p>Every method takes the envelope {@code {format, formatVersion, catalog}} as {@code root}. The
 * reader takes a plain value wherever the export writes a sourced cell, so a field is varied by
 * {@code put} on the row or the component the method returns; a link is varied by putting the
 * target's GUID as text. A localised text is an id into {@code texts.publicNames}: {@link #name}
 * adds one and points a field at it.
 */
final class P4kReducedRecords {

  /** The cell field holding a sourced value. */
  private static final String VALUE = "value";

  /** The cell field naming whether the value was read. */
  private static final String STATE = "state";

  /** The cell field every sourced cell carries. */
  private static final String ENCRYPTED = "containsEncryptedSource";

  /** The field of a row holding its GUID. */
  private static final String GUID = "guid";

  /** The field of a row holding its record name. */
  private static final String CLASS_NAME = "className";

  /** The selection of a completeness row that lists only some rows of its dataset. */
  private static final String RESTRICTED = "filtered";

  /** The item list. */
  static final String ITEMS = "items";

  /** The item definitions with their components. */
  static final String ITEM_DEFINITIONS = "definitions.items";

  /** The ship list. */
  static final String SHIPS = "ships";

  /** The cargo facts per ship. */
  static final String SHIP_FACTS = "projections.shipBaseFacts";

  /** The manufacturers. */
  static final String MANUFACTURERS = "definitions.manufacturers";

  /** The commodity records. */
  static final String COMMODITIES = "definitions.commodities";

  /** The commodities' names, groups and resource types. */
  static final String COMMODITY_PRESENTATION = "projections.commodityPresentation";

  /** The resource groups. */
  static final String RESOURCE_GROUPS = "definitions.resourceGroups";

  /** The parent of each resource group. */
  static final String RESOURCE_GROUP_PARENTS = "projections.resourceGroupParents";

  /** The resource types. */
  static final String RESOURCE_TYPES = "definitions.resourceTypes";

  /** The blueprint records. */
  static final String BLUEPRINTS = "definitions.blueprints";

  /** The blueprints' names, categories, products and ingredients. */
  static final String BLUEPRINT_PRESENTATION = "projections.blueprintPresentation";

  /** The tiers of each blueprint with their cost trees. */
  static final String BLUEPRINT_TIERS = "configurations.blueprintTiers";

  /** The starmap objects. */
  static final String STARMAP_OBJECTS = "definitions.starmapObjects";

  /** The starmap object types, whose names are the objects' types. */
  static final String STARMAP_TYPES = "definitions.starmapTypes";

  /** The system, entity and position of each placed starmap object. */
  static final String STARMAP_PLACEMENTS = "placements.starmapPlacements";

  /** The shops. */
  static final String SHOPS = "shops";

  /** The paints with their ships. */
  static final String PAINTS = "paints";

  /** The store slugs of ships. */
  static final String STORE_SLUGS = "shipStoreSlugs";

  /** The default loadouts of ships and vehicles. */
  static final String LOADOUTS = "loadouts";

  /** The fields every port states besides its name. */
  private static final List<String> PORT_FIELDS =
      List.of(
          "source",
          "minSize",
          "maxSize",
          "types",
          "flags",
          "mountFlags",
          "visibility",
          "portTags",
          "requiredTags",
          "displayNameKey",
          "itemGuid",
          "unresolved",
          "ports");

  /** The facility configurations, among them the cargo grids. */
  static final String FACILITIES = "configurations.facilities";

  /** The facilities each ship mounts. */
  static final String FACILITY_MOUNTS = "placements.facilityInstances";

  /** The public names, the table {@link #name} adds texts to. */
  static final String PUBLIC_NAMES = "texts.publicNames";

  /** The game texts: descriptions and other prose. */
  static final String GAME_TEXTS = "texts.gameTexts";

  /** The field of a stat row holding its item's GUID. */
  private static final String OWNER = "ownerGuid";

  /** The field of a cargo-facts row holding its ship's GUID. */
  private static final String SHIP_GUID = "shipGuid";

  /** The field naming the record index of a row's ship. */
  private static final String SHIP_INDEX = "shipRecordIndex";

  /** The field of a cargo object listing its mounted grids. */
  private static final String CARGO_MOUNTS = "mounts";

  /** The datasets an item's stats come from, each row keyed by {@value #OWNER}. */
  static final List<String> ITEM_STATS =
      List.of(
          "configurations.weaponActions",
          "configurations.shieldGenerators",
          "configurations.quantumDrives",
          "configurations.resourceComponents",
          "configurations.suitArmor",
          "configurations.clothing",
          "configurations.itemRadars",
          "configurations.attachableModifiers",
          "configurations.durability",
          "projections.weaponProjectileAmmoSelections",
          "projections.weaponCombatBases");

  private P4kReducedRecords() {}

  /**
   * Returns the catalogue inside the envelope.
   *
   * @param root the envelope
   * @return {@code catalog}
   */
  @NotNull
  static ObjectNode catalog(@NotNull ObjectNode root) {
    return (ObjectNode) root.get("catalog");
  }

  /**
   * Returns the rows of a dataset, a top-level list or a family member with {@code rows}.
   *
   * @param root the envelope
   * @param path the dataset path, e.g. {@code items} or {@code definitions.items}
   * @return the mutable rows
   */
  @NotNull
  static ArrayNode rows(@NotNull ObjectNode root, @NotNull String path) {
    int dot = path.indexOf('.');
    JsonNode table =
        dot < 0
            ? catalog(root).get(path)
            : catalog(root).get(path.substring(0, dot)).get(path.substring(dot + 1));
    if (table == null) {
      throw new IllegalArgumentException("No dataset " + path);
    }
    return (ArrayNode) (table.isArray() ? table : table.get("rows"));
  }

  /**
   * Unwraps a sourced cell, however deep, to the node it holds.
   *
   * @param node a cell or a plain node
   * @return the held node, mutable when it is an object or an array, or {@code null} for a cell
   *     without a value
   */
  @Nullable
  static JsonNode value(@Nullable JsonNode node) {
    JsonNode current = node;
    while (current != null && current.isObject() && current.has(STATE) && current.has(ENCRYPTED)) {
      current = current.get(VALUE);
    }
    return current;
  }

  /**
   * Reads a key field of a row as text, cell or not.
   *
   * @param row the row
   * @param field the field
   * @return the text, or {@code null}
   */
  @Nullable
  static String text(@NotNull JsonNode row, @NotNull String field) {
    JsonNode value = value(row.get(field));
    return value != null && value.isString() ? value.stringValue() : null;
  }

  /**
   * Finds the first row of a dataset whose key field holds the key.
   *
   * @param root the envelope
   * @param path the dataset path
   * @param keyField the key field, e.g. {@code guid}
   * @param key the key
   * @return the mutable row
   * @throws IllegalArgumentException when no row holds the key
   */
  @NotNull
  static ObjectNode row(
      @NotNull ObjectNode root,
      @NotNull String path,
      @NotNull String keyField,
      @NotNull String key) {
    for (JsonNode row : rows(root, path)) {
      if (key.equals(text(row, keyField))) {
        return (ObjectNode) row;
      }
    }
    throw new IllegalArgumentException("No " + path + " row with " + keyField + " " + key);
  }

  /**
   * Removes every row of a dataset whose key field holds the key.
   *
   * @param root the envelope
   * @param path the dataset path
   * @param keyField the key field
   * @param key the key
   */
  static void remove(
      @NotNull ObjectNode root,
      @NotNull String path,
      @NotNull String keyField,
      @NotNull String key) {
    ArrayNode rows = rows(root, path);
    for (int index = rows.size() - 1; index >= 0; index--) {
      if (key.equals(text(rows.get(index), keyField))) {
        rows.remove(index);
      }
    }
  }

  /**
   * Appends a copy of a row under another key.
   *
   * @param root the envelope
   * @param path the dataset path
   * @param keyField the key field
   * @param from the key of the row to copy
   * @param to the copy's key
   * @return the copy
   */
  @NotNull
  static ObjectNode copy(
      @NotNull ObjectNode root,
      @NotNull String path,
      @NotNull String keyField,
      @NotNull String from,
      @NotNull String to) {
    ObjectNode copy = row(root, path, keyField, from).deepCopy();
    copy.put(keyField, to);
    rows(root, path).add(copy);
    return copy;
  }

  /**
   * Adds a public name and returns its text id.
   *
   * @param root the envelope
   * @param key the localisation key, e.g. {@code @LOC_PLACEHOLDER}
   * @param en the English text, or {@code null}
   * @param de the German text, or {@code null}
   * @return the new text id
   */
  @NotNull
  static String text(
      @NotNull ObjectNode root, @NotNull String key, @Nullable String en, @Nullable String de) {
    ArrayNode names = rows(root, PUBLIC_NAMES);
    String id = "test:" + names.size() + ":" + key;
    ObjectNode row = names.addObject().put("id", id).put("key", key);
    ObjectNode translations = row.putObject("translations");
    translations.putObject("en").put("displayText", en);
    translations.putObject("de").put("displayText", de);
    return id;
  }

  /**
   * Adds a game text that a catalogue value names by its key, as a loadout port's display name,
   * every value a read cell of origin {@code UNENCRYPTED}.
   *
   * @param root the envelope
   * @param key the localisation key, e.g. {@code @itemport_slot}
   * @param en the English text, or {@code null}
   * @param de the German text, or {@code null}
   */
  static void gameText(
      @NotNull ObjectNode root, @NotNull String key, @Nullable String en, @Nullable String de) {
    ArrayNode texts = rows(root, GAME_TEXTS);
    String id = "text:" + texts.size() + ":" + key;
    ObjectNode row = texts.addObject();
    readCell(row, "id").put(VALUE, id);
    readCell(row, "key").put(VALUE, key);
    ObjectNode translations = readCell(row, "translations").putObject(VALUE);
    readCell(translations.putObject("en"), "displayText").put(VALUE, en);
    readCell(translations.putObject("de"), "displayText").put(VALUE, de);
  }

  /**
   * Puts a read cell of origin {@code UNENCRYPTED} without its value into a holder.
   *
   * @param holder the row or object holding the field
   * @param field the field
   * @return the cell, to put its value into
   */
  @NotNull
  private static ObjectNode readCell(@NotNull ObjectNode holder, @NotNull String field) {
    return holder.putObject(field).put(STATE, "present").put(ENCRYPTED, false);
  }

  /**
   * Points a text field at a new public name.
   *
   * @param root the envelope
   * @param holder the row or component holding the field
   * @param field the text field, e.g. {@code name}
   * @param en the English text, or {@code null}
   * @param de the German text, or {@code null}
   */
  static void name(
      @NotNull ObjectNode root,
      @NotNull ObjectNode holder,
      @NotNull String field,
      @Nullable String en,
      @Nullable String de) {
    String key = en == null ? "@LOC_PLACEHOLDER" : "@test_" + en.replace(' ', '_');
    holder.put(field, text(root, key, en, de));
  }

  /**
   * Reads one language's display text of a text-table row.
   *
   * @param row a {@code texts.publicNames} or {@code texts.gameTexts} row
   * @param language {@code en} or {@code de}
   * @return the display text, or {@code null} when the row has none
   */
  @Nullable
  static String displayText(@NotNull JsonNode row, @NotNull String language) {
    JsonNode translations = value(row.get("translations"));
    JsonNode translation = translations == null ? null : value(translations.get(language));
    return translation == null ? null : text(translation, "displayText");
  }

  /**
   * Changes one language of a text field and keeps its key and the other language: the field points
   * at a copy of its text with the new translation, so other holders of the text keep theirs.
   *
   * @param root the envelope
   * @param holder the row or component holding the field
   * @param field the text field, e.g. {@code name}
   * @param language {@code en} or {@code de}
   * @param text the new translation, or {@code null} for none
   */
  static void translate(
      @NotNull ObjectNode root,
      @NotNull ObjectNode holder,
      @NotNull String field,
      @NotNull String language,
      @Nullable String text) {
    String id = text(holder, field);
    ArrayNode names = rows(root, PUBLIC_NAMES);
    ObjectNode copy = null;
    for (String path : List.of(PUBLIC_NAMES, GAME_TEXTS)) {
      for (JsonNode row : rows(root, path)) {
        if (copy == null && id != null && id.equals(text(row, "id"))) {
          copy = (ObjectNode) row.deepCopy();
        }
      }
    }
    if (copy == null) {
      name(
          root,
          holder,
          field,
          "en".equals(language) ? text : null,
          "de".equals(language) ? text : null);
      return;
    }
    String newId = "test:" + names.size() + ":" + id;
    copy.put("id", newId);
    ObjectNode translations = (ObjectNode) value(copy.get("translations"));
    translations.putObject(language).put("displayText", text);
    copy.set("translations", translations);
    names.add(copy);
    holder.put(field, newId);
  }

  /**
   * Lists a dataset with a restricted selection, so the kinds built from it are partial.
   *
   * @param root the envelope
   * @param path the dataset path
   */
  static void partial(@NotNull ObjectNode root, @NotNull String path) {
    for (JsonNode row : catalog(root).get("completeness")) {
      if (path.equals(row.get("path").stringValue())) {
        ((ObjectNode) row).put("selection", RESTRICTED);
        return;
      }
    }
    throw new IllegalArgumentException("No completeness row " + path);
  }

  /**
   * States whether the export could read a dataset.
   *
   * @param root the envelope
   * @param path the path of a dataset below a family
   * @param availability the availability
   */
  static void available(
      @NotNull ObjectNode root, @NotNull String path, @NotNull String availability) {
    String[] names = path.split("\\.", 2);
    ((ObjectNode) catalog(root).get(names[0]).get(names[1])).put("availability", availability);
  }

  /**
   * Empties a dataset and drops its completeness row, as an export that does not state it.
   *
   * @param root the envelope
   * @param path the dataset path
   */
  static void withoutDataset(@NotNull ObjectNode root, @NotNull String path) {
    rows(root, path).removeAll();
    ((ArrayNode) catalog(root).get("completeness"))
        .removeIf(row -> path.equals(row.get("path").stringValue()));
  }

  /**
   * Finds the {@code items} row of an item: its GUID, class name, record path, item class and
   * playability.
   *
   * @param root the envelope
   * @param guid the item's GUID
   * @return the row
   */
  @NotNull
  static ObjectNode item(@NotNull ObjectNode root, @NotNull UUID guid) {
    return row(root, ITEMS, GUID, guid.toString());
  }

  /**
   * Finds a component of an item's definition.
   *
   * @param root the envelope
   * @param guid the item's GUID
   * @param kind the component kind, e.g. {@code attachment} or {@code physics}
   * @return the component's value
   */
  @NotNull
  static ObjectNode component(@NotNull ObjectNode root, @NotNull UUID guid, @NotNull String kind) {
    ObjectNode definition = row(root, ITEM_DEFINITIONS, GUID, guid.toString());
    JsonNode components = value(definition.get("components"));
    if (components != null) {
      for (JsonNode component : components) {
        JsonNode held = value(component);
        if (held != null && kind.equals(text(held, "kind"))) {
          return (ObjectNode) value(held.get(VALUE));
        }
      }
    }
    throw new IllegalArgumentException("No " + kind + " component of item " + guid);
  }

  /**
   * Finds the attachment component of an item: {@code itemType}, {@code itemSubtype}, {@code size},
   * {@code grade}, {@code manufacturer} (a link) and {@code localization}.
   *
   * @param root the envelope
   * @param guid the item's GUID
   * @return the component's value
   */
  @NotNull
  static ObjectNode attachment(@NotNull ObjectNode root, @NotNull UUID guid) {
    return component(root, guid, "attachment");
  }

  /**
   * Finds the physics component of an item, which holds its {@code mass}.
   *
   * @param root the envelope
   * @param guid the item's GUID
   * @return the component's value
   */
  @NotNull
  static ObjectNode physics(@NotNull ObjectNode root, @NotNull UUID guid) {
    return component(root, guid, "physics");
  }

  /**
   * Sets the manufacturer of an item.
   *
   * @param root the envelope
   * @param item the item's GUID
   * @param manufacturer the manufacturer's GUID
   */
  static void itemManufacturer(
      @NotNull ObjectNode root, @NotNull UUID item, @NotNull UUID manufacturer) {
    attachment(root, item).put("manufacturer", manufacturer.toString());
  }

  /**
   * Returns the localization of an item, whose {@code name} and {@code description} text ids {@link
   * #translate} and {@link #name} vary.
   *
   * @param root the envelope
   * @param guid the item's GUID
   * @return the localization object of its attachment component
   */
  @NotNull
  static ObjectNode itemLocalization(@NotNull ObjectNode root, @NotNull UUID guid) {
    return (ObjectNode) value(attachment(root, guid).get("localization"));
  }

  /**
   * Gives an item another English name and keeps its key and German name.
   *
   * @param root the envelope
   * @param guid the item's GUID
   * @param en the English name, or {@code null}
   */
  static void itemName(@NotNull ObjectNode root, @NotNull UUID guid, @Nullable String en) {
    translate(root, itemLocalization(root, guid), "name", "en", en);
  }

  /**
   * Appends a copy of an item, its {@code items} row, its definition and its stat rows, under
   * another GUID and class name.
   *
   * @param root the envelope
   * @param from the GUID of the item to copy
   * @param to the copy's GUID
   * @param className the copy's class name
   * @return the copy's {@code items} row
   */
  @NotNull
  static ObjectNode copyItem(
      @NotNull ObjectNode root, @NotNull UUID from, @NotNull UUID to, @NotNull String className) {
    for (String path : ITEM_STATS) {
      ArrayNode rows = rows(root, path);
      for (int index = 0, size = rows.size(); index < size; index++) {
        if (from.toString().equals(text(rows.get(index), OWNER))) {
          rows.add(((ObjectNode) rows.get(index).deepCopy()).put(OWNER, to.toString()));
        }
      }
    }
    copy(root, ITEM_DEFINITIONS, GUID, from.toString(), to.toString()).put(CLASS_NAME, className);
    return copy(root, ITEMS, GUID, from.toString(), to.toString()).put(CLASS_NAME, className);
  }

  /**
   * Removes an item: its {@code items} row, its definition and its stat rows.
   *
   * @param root the envelope
   * @param guid the item's GUID
   */
  static void removeItem(@NotNull ObjectNode root, @NotNull UUID guid) {
    for (String path : ITEM_STATS) {
      remove(root, path, OWNER, guid.toString());
    }
    unlistItem(root, guid);
  }

  /**
   * Removes an item's {@code items} row and its definition, and leaves its stat rows.
   *
   * @param root the envelope
   * @param guid the item's GUID
   */
  static void unlistItem(@NotNull ObjectNode root, @NotNull UUID guid) {
    remove(root, ITEM_DEFINITIONS, GUID, guid.toString());
    remove(root, ITEMS, GUID, guid.toString());
  }

  /**
   * Lists the GUIDs a dataset's rows hold in a key field.
   *
   * @param root the envelope
   * @param path the dataset path
   * @param keyField the key field
   * @return the GUIDs in row order
   */
  @NotNull
  static List<UUID> keys(@NotNull ObjectNode root, @NotNull String path, @NotNull String keyField) {
    List<UUID> out = new ArrayList<>();
    for (JsonNode row : rows(root, path)) {
      String key = text(row, keyField);
      if (key != null) {
        out.add(UUID.fromString(key));
      }
    }
    return out;
  }

  /**
   * Moves an item to another GUID: its {@code items} row, its definition and its stat rows.
   *
   * @param root the envelope
   * @param from the item's GUID
   * @param to its new GUID
   * @return its {@code items} row
   */
  @NotNull
  static ObjectNode renameItem(@NotNull ObjectNode root, @NotNull UUID from, @NotNull UUID to) {
    for (String path : ITEM_STATS) {
      for (JsonNode row : rows(root, path)) {
        if (from.toString().equals(text(row, OWNER))) {
          ((ObjectNode) row).put(OWNER, to.toString());
        }
      }
    }
    row(root, ITEM_DEFINITIONS, GUID, from.toString()).put(GUID, to.toString());
    return item(root, from).put(GUID, to.toString());
  }

  /**
   * Finds the {@code ships} row of a ship: its identity, {@code name}, {@code role} and {@code
   * career} text ids, {@code vehicleManufacturer}, {@code playability}, {@code variantOf} (a link),
   * {@code crewSize}, {@code mass}, {@code hullHealth}, {@code size}, {@code vehicleKind} and
   * {@code insurance}.
   *
   * @param root the envelope
   * @param guid the ship's GUID
   * @return the row
   */
  @NotNull
  static ObjectNode ship(@NotNull ObjectNode root, @NotNull UUID guid) {
    return row(root, SHIPS, GUID, guid.toString());
  }

  /**
   * Finds the cargo facts of a ship: {@code scu}, {@code scuComplete} and {@code gridsWithIssue}.
   *
   * @param root the envelope
   * @param guid the ship's GUID
   * @return the cargo object of its {@code projections.shipBaseFacts} row
   */
  @NotNull
  static ObjectNode cargo(@NotNull ObjectNode root, @NotNull UUID guid) {
    return (ObjectNode) value(row(root, SHIP_FACTS, SHIP_GUID, guid.toString()).get("cargo"));
  }

  /**
   * Adds a cargo grid that holds containers, every value a read cell of origin {@code UNENCRYPTED}.
   *
   * @param root the envelope
   * @param owner the GUID of the grid's physical owner
   * @param ordinal the grid component's ordinal on its owner
   * @param minimum the smallest permitted item size, {@code x, y, z} in metres
   * @param maximum the largest permitted item size
   * @param interior the interior
   * @return the row, to vary
   */
  @NotNull
  static ObjectNode cargoGrid(
      @NotNull ObjectNode root,
      @NotNull UUID owner,
      int ordinal,
      double @NotNull [] minimum,
      double @NotNull [] maximum,
      double @NotNull [] interior) {
    ObjectNode row = rows(root, FACILITIES).addObject().put("kind", "cargoGrid");
    readCell(row, OWNER).put(VALUE, owner.toString());
    readCell(row, "componentOrdinal").put(VALUE, ordinal);
    vector(row, "minPermittedItemSize", minimum);
    vector(row, "maxPermittedItemSize", maximum);
    vector(row, "interiorDimensions", interior);
    readCell(row, "miningOnly").put(VALUE, false);
    return row;
  }

  /**
   * States a ship's cargo by purpose as p4kx 0.5.7 writes it, every value of origin {@code
   * UNENCRYPTED}, and clears its mounts.
   *
   * @param root the envelope
   * @param ship the ship's GUID
   * @param freight the normal cargo in SCU, or {@code null} for an incomplete one
   * @param crafting the workbench storage in SCU, or {@code null} for an incomplete one
   * @param mining the mining storage in SCU, or {@code null} for an incomplete one
   * @param installed every grid together in SCU
   * @return the cargo object, to vary
   */
  @NotNull
  static ObjectNode cargoByPurpose(
      @NotNull ObjectNode root,
      @NotNull UUID ship,
      @Nullable Double freight,
      @Nullable Double crafting,
      @Nullable Double mining,
      double installed) {
    ObjectNode cargo = cargo(root, ship);
    readCell(cargo, "scu").put(VALUE, installed);
    cargo.put("scuComplete", true).put("unresolvedLoadout", false);
    cargo.putArray(CARGO_MOUNTS);
    cargoRole(cargo, "freight", freight);
    cargoRole(cargo, "crafting", crafting);
    cargoRole(cargo, "mining", mining);
    return cargo;
  }

  /**
   * States the capacity of one purpose.
   *
   * @param cargo the cargo object
   * @param role the role's field
   * @param scu the capacity in SCU, or {@code null} for an incomplete one
   */
  private static void cargoRole(
      @NotNull ObjectNode cargo, @NotNull String role, @Nullable Double scu) {
    cargo.putObject(role).put("scu", scu).put("complete", scu != null).put(ENCRYPTED, false);
  }

  /**
   * Adds a cargo grid to the mounts of a ship's cargo.
   *
   * @param root the envelope
   * @param ship the ship's GUID
   * @param purpose the grid's purpose, or {@code null} for an unreadable one
   * @param port the positions from the top level of the loadout down to the port
   * @return the mount, to vary
   */
  @NotNull
  static ObjectNode cargoMount(
      @NotNull ObjectNode root, @NotNull UUID ship, @Nullable String purpose, int... port) {
    ObjectNode mount = ((ArrayNode) cargo(root, ship).get(CARGO_MOUNTS)).addObject();
    portPosition(mount, root, ship, port);
    if (purpose == null) {
      mount.putObject("purpose").put(STATE, "unreadable").putNull(VALUE).putNull(ENCRYPTED);
    } else {
      readCell(mount, "purpose").put(VALUE, purpose);
    }
    return mount;
  }

  /**
   * Writes the place of a port of a ship's loadout.
   *
   * @param holder receives the {@code position} cell
   * @param root the envelope
   * @param ship the ship's GUID
   * @param port the positions from the top level of the loadout down to the port
   */
  private static void portPosition(
      @NotNull ObjectNode holder, @NotNull ObjectNode root, @NotNull UUID ship, int... port) {
    ObjectNode position = readCell(holder, "position").putObject(VALUE);
    position.put("loadoutRecordIndex", shipRecordIndex(root, ship));
    ArrayNode ordinals = position.putArray("portOrdinals");
    for (int ordinal : port) {
      ordinals.add(ordinal);
    }
  }

  private static long shipRecordIndex(@NotNull ObjectNode root, @NotNull UUID ship) {
    return value(row(root, SHIP_FACTS, SHIP_GUID, ship.toString()).get(SHIP_INDEX)).asLong();
  }

  /**
   * Mounts a facility on a ship, as a loadout placement of origin {@code UNENCRYPTED}.
   *
   * @param root the envelope
   * @param ship the ship's GUID
   * @param owner the GUID of the facility's physical owner
   * @param ordinal the facility component's ordinal on its owner
   * @param port the positions from the top level of the loadout down to the port
   */
  static void mountFacility(
      @NotNull ObjectNode root, @NotNull UUID ship, @NotNull UUID owner, int ordinal, int... port) {
    ObjectNode row = rows(root, FACILITY_MOUNTS).addObject();
    readCell(row, SHIP_GUID).put(VALUE, ship.toString());
    readCell(row, SHIP_INDEX).put(VALUE, shipRecordIndex(root, ship));
    portPosition(row.putObject("source").put("kind", "loadout"), root, ship, port);
    ObjectNode facility =
        row.putArray("configurations").addObject().put("kind", "facility").putObject("owner");
    readCell(facility, OWNER).put(VALUE, owner.toString());
    readCell(facility, "componentOrdinal").put(VALUE, ordinal);
  }

  /**
   * Gives an item the space it takes in a cargo grid, as p4kx 0.5.3 states it on the attachment of
   * a cargo item, every value a read cell of origin {@code UNENCRYPTED}.
   *
   * @param root the envelope
   * @param item the item's GUID
   * @param scu the occupancy volume in SCU
   * @param dimensions the occupancy dimensions, {@code x, y, z} in metres
   */
  static void occupancy(
      @NotNull ObjectNode root, @NotNull UUID item, double scu, double @NotNull [] dimensions) {
    ObjectNode attachment = attachment(root, item);
    ObjectNode volume = readCell(attachment, "inventoryOccupancyVolume").putObject(VALUE);
    volume.put("kind", "standardCargoUnit");
    readCell(volume, "sourceType").put(VALUE, "SStandardCargoUnit");
    readCell(volume, "standardCargoUnits").putObject(VALUE).put("type", "f32").put("finite", scu);
    vector(attachment, "inventoryOccupancyDimensions", dimensions);
  }

  /**
   * Puts a vector cell whose axes are read cells of 32-bit floats into a holder.
   *
   * @param holder the row or object holding the field
   * @param field the field
   * @param extents the extents, {@code x, y, z}
   */
  private static void vector(
      @NotNull ObjectNode holder, @NotNull String field, double @NotNull [] extents) {
    ObjectNode vector = readCell(holder, field).putObject(VALUE);
    String[] axes = {"x", "y", "z"};
    for (int axis = 0; axis < axes.length; axis++) {
      readCell(vector, axes[axis]).putObject(VALUE).put("type", "f32").put("finite", extents[axis]);
    }
  }

  /**
   * Sets the manufacturer of a ship.
   *
   * @param root the envelope
   * @param ship the ship's GUID
   * @param manufacturer the manufacturer's GUID
   */
  static void shipManufacturer(
      @NotNull ObjectNode root, @NotNull UUID ship, @NotNull UUID manufacturer) {
    ship(root, ship).putObject("vehicleManufacturer").put("manufacturer", manufacturer.toString());
  }

  /**
   * Appends a copy of a ship, its {@code ships} row and its cargo facts, under another GUID and
   * class name; its loadout is not copied.
   *
   * @param root the envelope
   * @param from the GUID of the ship to copy
   * @param to the copy's GUID
   * @param className the copy's class name
   * @return the copy's {@code ships} row
   */
  @NotNull
  static ObjectNode copyShip(
      @NotNull ObjectNode root, @NotNull UUID from, @NotNull UUID to, @NotNull String className) {
    copy(root, SHIP_FACTS, SHIP_GUID, from.toString(), to.toString());
    return copy(root, SHIPS, GUID, from.toString(), to.toString()).put(CLASS_NAME, className);
  }

  /**
   * Removes a ship: its {@code ships} row and its cargo facts; its loadout stays.
   *
   * @param root the envelope
   * @param guid the ship's GUID
   */
  static void removeShip(@NotNull ObjectNode root, @NotNull UUID guid) {
    remove(root, SHIP_FACTS, SHIP_GUID, guid.toString());
    remove(root, SHIPS, GUID, guid.toString());
  }

  /**
   * Moves a ship to another GUID: its {@code ships} row and its cargo facts; its loadout keeps the
   * old GUID.
   *
   * @param root the envelope
   * @param from the ship's GUID
   * @param to its new GUID
   * @return its {@code ships} row
   */
  @NotNull
  static ObjectNode renameShip(@NotNull ObjectNode root, @NotNull UUID from, @NotNull UUID to) {
    row(root, SHIP_FACTS, SHIP_GUID, from.toString()).put(SHIP_GUID, to.toString());
    return ship(root, from).put(GUID, to.toString());
  }

  /**
   * Finds the loadout of a ship or vehicle.
   *
   * @param root the envelope
   * @param entity the entity's GUID
   * @return the {@code loadouts} row, whose {@code ports} nest
   */
  @NotNull
  static ObjectNode loadout(@NotNull ObjectNode root, @NotNull UUID entity) {
    return row(root, LOADOUTS, "entityGuid", entity.toString());
  }

  /**
   * Hands the loadout of a ship or vehicle to another entity.
   *
   * @param root the envelope
   * @param from the GUID the loadout belongs to
   * @param to the GUID it belongs to afterwards
   */
  static void moveLoadout(@NotNull ObjectNode root, @NotNull UUID from, @NotNull UUID to) {
    loadout(root, from).put("entityGuid", to.toString());
  }

  /**
   * Returns the ports of a loadout or of a port.
   *
   * @param holder a {@code loadouts} row or a port
   * @return the mutable ports, each a port object or a cell holding one
   */
  @NotNull
  static ArrayNode ports(@NotNull ObjectNode holder) {
    return (ArrayNode) value(holder.get("ports"));
  }

  /**
   * Returns one port of a loadout or of a port.
   *
   * @param holder a {@code loadouts} row or a port
   * @param name the port's name
   * @return the port
   */
  @NotNull
  static ObjectNode port(@NotNull ObjectNode holder, @NotNull String name) {
    for (JsonNode port : ports(holder)) {
      JsonNode held = value(port);
      if (held != null && name.equals(text(held, "name"))) {
        return (ObjectNode) held;
      }
    }
    throw new IllegalArgumentException("No port " + name);
  }

  /**
   * Adds a port with nothing but its name.
   *
   * @param holder a {@code loadouts} row or a port
   * @param name the port's name
   * @return the port
   */
  @NotNull
  static ObjectNode addPort(@NotNull ObjectNode holder, @NotNull String name) {
    ObjectNode port = ports(holder).addObject();
    PORT_FIELDS.forEach(port::putNull);
    return port.put("name", name);
  }

  /**
   * Finds the record of a manufacturer: its identity, {@code code} and {@code localization} with
   * the {@code name} and {@code description} text ids.
   *
   * @param root the envelope
   * @param guid the manufacturer's GUID
   * @return the row
   */
  @NotNull
  static ObjectNode manufacturer(@NotNull ObjectNode root, @NotNull UUID guid) {
    return row(root, MANUFACTURERS, GUID, guid.toString());
  }

  /**
   * Returns the localization of a manufacturer, whose {@code name} and {@code description} {@link
   * #name} varies.
   *
   * @param root the envelope
   * @param guid the manufacturer's GUID
   * @return the localization object
   */
  @NotNull
  static ObjectNode manufacturerLocalization(@NotNull ObjectNode root, @NotNull UUID guid) {
    return (ObjectNode) value(manufacturer(root, guid).get("localization"));
  }

  /**
   * Appends a copy of a manufacturer under another GUID, class name and code.
   *
   * @param root the envelope
   * @param from the GUID of the manufacturer to copy
   * @param to the copy's GUID
   * @param className the copy's class name
   * @param code the copy's code
   * @return the copy
   */
  @NotNull
  static ObjectNode copyManufacturer(
      @NotNull ObjectNode root,
      @NotNull UUID from,
      @NotNull UUID to,
      @NotNull String className,
      @NotNull String code) {
    return copy(root, MANUFACTURERS, GUID, from.toString(), to.toString())
        .put(CLASS_NAME, className)
        .put("code", code);
  }

  /**
   * Finds the record of a commodity: its GUID, class name and record path.
   *
   * @param root the envelope
   * @param guid the commodity's GUID
   * @return the row
   */
  @NotNull
  static ObjectNode commodity(@NotNull ObjectNode root, @NotNull UUID guid) {
    return row(root, COMMODITIES, GUID, guid.toString());
  }

  /**
   * Finds the presentation of a commodity: its {@code name} and {@code description} text ids and
   * the links {@code typeGuid} (its resource group), {@code subtypeGuid} and {@code
   * refinedSubtypeGuid} (resource types).
   *
   * @param root the envelope
   * @param guid the commodity's GUID
   * @return the row
   */
  @NotNull
  static ObjectNode commodityPresentation(@NotNull ObjectNode root, @NotNull UUID guid) {
    return row(root, COMMODITY_PRESENTATION, "commodityGuid", guid.toString());
  }

  /**
   * Appends a copy of a commodity, its record and its presentation, under another GUID and class
   * name.
   *
   * @param root the envelope
   * @param from the GUID of the commodity to copy
   * @param to the copy's GUID
   * @param className the copy's class name
   * @return the copy's presentation
   */
  @NotNull
  static ObjectNode copyCommodity(
      @NotNull ObjectNode root, @NotNull UUID from, @NotNull UUID to, @NotNull String className) {
    copy(root, COMMODITIES, GUID, from.toString(), to.toString()).put(CLASS_NAME, className);
    return copy(root, COMMODITY_PRESENTATION, "commodityGuid", from.toString(), to.toString());
  }

  /**
   * Moves a commodity, its record and its presentation, to another GUID.
   *
   * @param root the envelope
   * @param from the commodity's GUID
   * @param to its new GUID
   * @return its presentation
   */
  @NotNull
  static ObjectNode renameCommodity(
      @NotNull ObjectNode root, @NotNull UUID from, @NotNull UUID to) {
    commodity(root, from).put(GUID, to.toString());
    return commodityPresentation(root, from).put("commodityGuid", to.toString());
  }

  /**
   * Removes a commodity, its record and its presentation.
   *
   * @param root the envelope
   * @param guid the commodity's GUID
   */
  static void removeCommodity(@NotNull ObjectNode root, @NotNull UUID guid) {
    remove(root, COMMODITIES, GUID, guid.toString());
    remove(root, COMMODITY_PRESENTATION, "commodityGuid", guid.toString());
  }

  /**
   * Appends a resource group with its parent.
   *
   * @param root the envelope
   * @param guid the group's GUID
   * @param className the group's class name
   * @param recordPath the group's record path
   * @param en the English name, or {@code null} for none
   * @param de the German name, or {@code null}
   * @param parent the parent group's GUID, or {@code null}
   * @return the group's record
   */
  @NotNull
  static ObjectNode addResourceGroup(
      @NotNull ObjectNode root,
      @NotNull UUID guid,
      @NotNull String className,
      @NotNull String recordPath,
      @Nullable String en,
      @Nullable String de,
      @Nullable UUID parent) {
    ObjectNode group =
        rows(root, RESOURCE_GROUPS)
            .addObject()
            .put(GUID, guid.toString())
            .put(CLASS_NAME, className)
            .put("recordPath", recordPath);
    name(root, group, "name", en, de);
    rows(root, RESOURCE_GROUP_PARENTS)
        .addObject()
        .put(GUID, guid.toString())
        .put("parent", parent == null ? null : parent.toString());
    return group;
  }

  /**
   * Finds the parent row of a resource group, whose {@code parent} is a link.
   *
   * @param root the envelope
   * @param guid the group's GUID
   * @return the row
   */
  @NotNull
  static ObjectNode resourceGroupParent(@NotNull ObjectNode root, @NotNull UUID guid) {
    return row(root, RESOURCE_GROUP_PARENTS, GUID, guid.toString());
  }

  /**
   * Appends a resource type.
   *
   * @param root the envelope
   * @param guid the type's GUID
   * @param className the type's class name
   * @param recordPath the type's record path
   * @param en the English name, or {@code null} for none
   * @param groups the GUIDs of its resource groups
   * @return the type's record
   */
  @NotNull
  static ObjectNode addResourceType(
      @NotNull ObjectNode root,
      @NotNull UUID guid,
      @NotNull String className,
      @NotNull String recordPath,
      @Nullable String en,
      @NotNull UUID... groups) {
    ObjectNode type =
        rows(root, RESOURCE_TYPES)
            .addObject()
            .put(GUID, guid.toString())
            .put(CLASS_NAME, className)
            .put("recordPath", recordPath);
    name(root, type, "name", en, null);
    ArrayNode list = type.putArray("groupGuids");
    for (UUID group : groups) {
      list.add(group.toString());
    }
    return type;
  }

  /**
   * Finds the record of a blueprint: its GUID, class name, record path and {@code recordIndex},
   * which its presentation and tiers name.
   *
   * @param root the envelope
   * @param guid the blueprint's GUID
   * @return the row
   */
  @NotNull
  static ObjectNode blueprint(@NotNull ObjectNode root, @NotNull UUID guid) {
    return row(root, BLUEPRINTS, GUID, guid.toString());
  }

  /**
   * Appends a copy of a blueprint, its definition, its presentation and its tiers, under another
   * GUID, class name and record index.
   *
   * @param root the envelope
   * @param from the GUID of the blueprint to copy
   * @param to the copy's GUID
   * @param className the copy's class name
   */
  static void copyBlueprint(
      @NotNull ObjectNode root, @NotNull UUID from, @NotNull UUID to, @NotNull String className) {
    long index = 1;
    for (JsonNode row : rows(root, BLUEPRINTS)) {
      index = Math.max(index, value(row.get("recordIndex")).asLong() + 1);
    }
    for (String path : List.of(BLUEPRINT_PRESENTATION, BLUEPRINT_TIERS)) {
      for (ObjectNode row : blueprintRows(root, path, from)) {
        ObjectNode copy = row.deepCopy();
        ((ObjectNode) value(copy.get("blueprint"))).put("recordIndex", index);
        rows(root, path).add(copy);
      }
    }
    copy(root, BLUEPRINTS, GUID, from.toString(), to.toString())
        .put(CLASS_NAME, className)
        .put("recordIndex", index);
  }

  /**
   * Finds the presentation of a blueprint: its {@code name} text id and the links {@code category}
   * and {@code producedItem}, its {@code ingredients}, {@code defaultAvailable} and {@code
   * dismantle}.
   *
   * @param root the envelope
   * @param guid the blueprint's GUID
   * @return the row
   */
  @NotNull
  static ObjectNode blueprintPresentation(@NotNull ObjectNode root, @NotNull UUID guid) {
    return blueprintRows(root, BLUEPRINT_PRESENTATION, guid).getFirst();
  }

  /**
   * Finds the tiers of a blueprint, each with {@code tierIndex}, {@code craftTimeSeconds}, {@code
   * costs} (positions with their {@code meaning} and {@code context}), {@code mandatory} and {@code
   * optional}.
   *
   * @param root the envelope
   * @param guid the blueprint's GUID
   * @return the tier rows in catalogue order
   */
  @NotNull
  static List<ObjectNode> blueprintTiers(@NotNull ObjectNode root, @NotNull UUID guid) {
    return blueprintRows(root, BLUEPRINT_TIERS, guid);
  }

  /**
   * Builds the position of a cost of tier 0 below its mandatory root.
   *
   * @param tier a tier row, the factory of the node
   * @param options the option index at each level below the root, none for the root
   * @return the position
   */
  @NotNull
  static ObjectNode costPosition(@NotNull ObjectNode tier, int... options) {
    ObjectNode position = tier.objectNode().put("tierIndex", 0);
    position.putObject("root").put("type", "mandatory");
    ArrayNode path = position.putArray("options");
    for (int option : options) {
      path.add(option);
    }
    return position;
  }

  /**
   * Returns the costs of a tier, each addressed by its position.
   *
   * @param tier the tier row
   * @return the mutable costs
   */
  @NotNull
  static ArrayNode costs(@NotNull ObjectNode tier) {
    return (ArrayNode) value(tier.get("costs"));
  }

  /**
   * Finds the cost of tier 0 at a position below its mandatory root.
   *
   * @param tier the tier row
   * @param options the option index at each level below the root, none for the root
   * @return the cost
   * @throws IllegalArgumentException when no cost stands there
   */
  @NotNull
  static ObjectNode cost(@NotNull ObjectNode tier, int... options) {
    ObjectNode position = costPosition(tier, options);
    for (JsonNode cost : costs(tier)) {
      if (position.equals(value(cost.get("position")))) {
        return (ObjectNode) cost;
      }
    }
    throw new IllegalArgumentException("No cost at " + position);
  }

  /**
   * Returns what a cost is: its type, count, debug name, options, resource and quantity.
   *
   * @param cost the cost
   * @return the mutable meaning
   */
  @NotNull
  static ObjectNode meaning(@NotNull ObjectNode cost) {
    return (ObjectNode) value(cost.get("meaning"));
  }

  /**
   * Returns where a cost stands: its quantity multiplier and modifiers.
   *
   * @param cost the cost
   * @return the mutable context
   */
  @NotNull
  static ObjectNode context(@NotNull ObjectNode cost) {
    return (ObjectNode) value(cost.get("context"));
  }

  /**
   * Finds the rows of a dataset keyed by a blueprint's record index.
   *
   * @param root the envelope
   * @param path the dataset path
   * @param guid the blueprint's GUID
   * @return the rows, at least one
   */
  @NotNull
  private static List<ObjectNode> blueprintRows(
      @NotNull ObjectNode root, @NotNull String path, @NotNull UUID guid) {
    JsonNode index = value(blueprint(root, guid).get("recordIndex"));
    List<ObjectNode> out = new ArrayList<>();
    for (JsonNode row : rows(root, path)) {
      JsonNode named = value(value(row.get("blueprint")).get("recordIndex"));
      if (index != null && named != null && index.asLong() == named.asLong()) {
        out.add((ObjectNode) row);
      }
    }
    if (out.isEmpty()) {
      throw new IllegalArgumentException("No " + path + " row of blueprint " + guid);
    }
    return out;
  }
}
