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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kDefaultMounts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Joins {@code items} with {@code definitions.items} by GUID into the catalogue's items: the item
 * row names the record and its default mounts, its attachment component the type, size, grade,
 * manufacturer and texts, its physics component the mass.
 */
final class P4kReducedItems {

  /** The item list. */
  static final String ITEMS = "items";

  /** The item definitions with their components. */
  static final String DEFINITIONS = "definitions.items";

  /** The datasets this part reads besides the stat sources. */
  static final Set<String> PATHS = Set.of(ITEMS, DEFINITIONS);

  /** The items in catalogue order. */
  private final List<Item> items = new ArrayList<>();

  /** The definitions by GUID; the first row of a GUID counts. */
  private final Map<String, Definition> definitions = new HashMap<>();

  /**
   * One row of {@code items}.
   *
   * @param guid the GUID
   * @param className the record name
   * @param recordPath the record path
   * @param itemClass the item class, or {@code null}
   * @param playability the playability, or {@code null}
   * @param defaultMounts the default mounts per vehicle, or {@code null}
   */
  private record Item(
      @Nullable String guid,
      @Nullable String className,
      @Nullable String recordPath,
      @Nullable String itemClass,
      @Nullable String playability,
      @Nullable P4kDefaultMounts defaultMounts) {}

  /**
   * The parts of one item definition the catalogue's items carry.
   *
   * @param type the attachment type
   * @param subType the attachment subtype
   * @param size the attachment size
   * @param grade the attachment grade
   * @param manufacturerGuid the attachment's manufacturer
   * @param nameId the text id of the name
   * @param descriptionId the text id of the description
   * @param mass the physics mass
   */
  private record Definition(
      @Nullable String type,
      @Nullable String subType,
      @Nullable Integer size,
      @Nullable Integer grade,
      @Nullable String manufacturerGuid,
      @Nullable String nameId,
      @Nullable String descriptionId,
      @Nullable Double mass) {}

  /**
   * Takes one row.
   *
   * @param path {@link #ITEMS} or {@link #DEFINITIONS}
   * @param row the row
   */
  void accept(@NotNull String path, @NotNull JsonNode row) {
    if (ITEMS.equals(path)) {
      items.add(
          new Item(
              P4kReducedCells.text(row.get("guid")),
              P4kReducedCells.text(row.get("className")),
              P4kReducedCells.text(row.get("recordPath")),
              P4kReducedCells.text(row.get("itemClass")),
              P4kReducedCells.text(row.get("playability")),
              P4kReducedDefaultMounts.read(row.get(P4kDefaultMounts.FIELD))));
      return;
    }
    String guid = P4kReducedCells.text(row.get("guid"));
    if (guid != null && !definitions.containsKey(guid)) {
      definitions.put(guid, definition(row));
    }
  }

  /**
   * Builds the catalogue's items in the order of {@code items}.
   *
   * @param texts the text tables
   * @param stats the stat sources
   * @return the items
   */
  @NotNull
  List<P4kItemDto> build(@NotNull P4kReducedTexts texts, @NotNull P4kReducedItemStats stats) {
    List<P4kItemDto> out = new ArrayList<>(items.size());
    Definition empty = new Definition(null, null, null, null, null, null, null, null);
    for (Item item : items) {
      Definition definition =
          item.guid() == null ? empty : definitions.getOrDefault(item.guid(), empty);
      out.add(
          new P4kItemDto(
              item.guid(),
              item.className(),
              item.recordPath(),
              texts.resolve(definition.nameId()),
              texts.resolve(definition.descriptionId()),
              definition.type(),
              definition.subType(),
              definition.size(),
              definition.grade(),
              item.itemClass(),
              definition.mass(),
              definition.manufacturerGuid(),
              item.playability(),
              item.guid() == null ? null : stats.build(item.guid(), definition.type()),
              item.defaultMounts()));
    }
    return out;
  }

  /**
   * Reads the parts of a definition row the items carry.
   *
   * @param row the {@code definitions.items} row
   * @return the definition
   */
  @NotNull
  private static Definition definition(@NotNull JsonNode row) {
    JsonNode attachment = null;
    JsonNode physics = null;
    for (JsonNode component : P4kReducedCells.list(row.get("components"))) {
      String kind = P4kReducedCells.text(component.get("kind"));
      if (attachment == null && "attachment".equals(kind)) {
        attachment = P4kReducedCells.value(component.get("value"));
      } else if (physics == null && "physics".equals(kind)) {
        physics = P4kReducedCells.value(component.get("value"));
      }
    }
    JsonNode localization = P4kReducedCells.field(attachment, "localization");
    return new Definition(
        P4kReducedCells.text(P4kReducedCells.field(attachment, "itemType")),
        P4kReducedCells.text(P4kReducedCells.field(attachment, "itemSubtype")),
        P4kReducedCells.integer(P4kReducedCells.field(attachment, "size")),
        P4kReducedCells.integer(P4kReducedCells.field(attachment, "grade")),
        P4kReducedCells.link(P4kReducedCells.value(attachment).get("manufacturer")),
        P4kReducedCells.text(localization.get("name")),
        P4kReducedCells.text(localization.get("description")),
        P4kReducedCells.number(P4kReducedCells.field(physics, "mass")));
  }
}
