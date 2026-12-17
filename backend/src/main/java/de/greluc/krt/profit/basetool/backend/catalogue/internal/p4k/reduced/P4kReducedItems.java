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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kDefaultMounts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemTags;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Joins {@code items} with {@code definitions.items} by GUID into the catalogue's items: the item
 * row names the record and its default mounts, its attachment component the type, size, grade,
 * tags, manufacturer, texts and, for a cargo item, the space it takes in a cargo grid, its physics
 * component the mass. Each value but the default mounts keeps the origin of the cell it is read
 * from (REQ-P4K-085).
 */
final class P4kReducedItems {

  /** What separates the tags in an attachment's {@code tags} and {@code requiredTags} text. */
  private static final Pattern TAG_SEPARATOR = Pattern.compile("\\s+");

  /** The item list. */
  static final String ITEMS = "items";

  /** The item definitions with their components. */
  static final String DEFINITIONS = "definitions.items";

  /** The datasets this part reads besides the stat sources. */
  static final Set<String> PATHS = Set.of(ITEMS, DEFINITIONS);

  /** The definition of an item {@code definitions.items} does not list. */
  private static final Definition EMPTY =
      new Definition(
          P4kSourced.absent(),
          P4kSourced.absent(),
          P4kSourced.absent(),
          P4kSourced.absent(),
          P4kSourced.absent(),
          P4kSourced.absent(),
          P4kSourced.absent(),
          P4kSourced.absent(),
          null,
          P4kSourced.absent());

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
   * @param identityOrigin the origin of the GUID, the record name and the record path
   * @param itemClass the item class
   * @param playability the playability, or {@code null}
   * @param defaultMounts the default mounts per vehicle, or {@code null}
   */
  private record Item(
      @Nullable String guid,
      @Nullable String className,
      @Nullable String recordPath,
      @NotNull P4kValueOrigin identityOrigin,
      @NotNull P4kSourced<String> itemClass,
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
   * @param tags the attachment's tags, or {@code null} when it does not state them
   * @param occupancy the space a cargo item takes in a cargo grid, absent for any other item
   */
  private record Definition(
      @NotNull P4kSourced<String> type,
      @NotNull P4kSourced<String> subType,
      @NotNull P4kSourced<Integer> size,
      @NotNull P4kSourced<Integer> grade,
      @NotNull P4kSourced<String> manufacturerGuid,
      @NotNull P4kSourced<String> nameId,
      @NotNull P4kSourced<String> descriptionId,
      @NotNull P4kSourced<Double> mass,
      @Nullable P4kItemTags tags,
      @NotNull P4kSourced<P4kCargoShape> occupancy) {}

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
              P4kReducedCells.identityOrigin(row),
              P4kReducedCells.sourcedText(row.get("itemClass")),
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
   * @param fuelTanks the fuel tank capacities
   * @param miningLasers the mining laser components
   * @return the items
   */
  @NotNull
  List<P4kItemDto> build(
      @NotNull P4kReducedTexts texts,
      @NotNull P4kReducedItemStats stats,
      @NotNull P4kReducedFuelTanks fuelTanks,
      @NotNull P4kReducedMiningLasers miningLasers) {
    List<P4kItemDto> out = new ArrayList<>(items.size());
    for (Item item : items) {
      Definition definition =
          item.guid() == null ? EMPTY : definitions.getOrDefault(item.guid(), EMPTY);
      out.add(
          new P4kItemDto(
              item.guid(),
              item.className(),
              item.recordPath(),
              item.identityOrigin(),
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
              item.guid() == null ? null : stats.build(item.guid(), definition.type().value()),
              item.defaultMounts(),
              item.guid() == null ? null : fuelTanks.capacity(item.guid()),
              definition.tags(),
              item.guid() == null ? null : miningLasers.laser(item.guid())));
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
        attachment = component.get("value");
      } else if (physics == null && "physics".equals(kind)) {
        physics = component.get("value");
      }
    }
    JsonNode localization = P4kReducedCells.field(attachment, "localization");
    return new Definition(
        P4kReducedCells.sourcedText(P4kReducedCells.child(attachment, "itemType")),
        P4kReducedCells.sourcedText(P4kReducedCells.child(attachment, "itemSubtype")),
        P4kReducedCells.sourcedInteger(P4kReducedCells.child(attachment, "size")),
        P4kReducedCells.sourcedInteger(P4kReducedCells.child(attachment, "grade")),
        P4kReducedCells.sourcedLink(P4kReducedCells.child(attachment, "manufacturer")),
        P4kReducedCells.sourcedText(localization.get("name")),
        P4kReducedCells.sourcedText(localization.get("description")),
        P4kReducedCells.sourcedNumber(P4kReducedCells.child(physics, "mass")),
        tags(
            P4kReducedCells.sourcedText(P4kReducedCells.child(attachment, "tags")),
            P4kReducedCells.sourcedText(P4kReducedCells.child(attachment, "requiredTags"))),
        occupancy(attachment));
  }

  /**
   * Collects the space the cargo items take in a cargo grid, each distinct shape once
   * (REQ-P4K-104).
   *
   * @return the shapes, each with {@link P4kValueOrigin#UNENCRYPTED} when one definition states it
   *     in readable cells, else {@link P4kValueOrigin#ENCRYPTED}
   */
  @NotNull
  Map<P4kCargoShape, P4kValueOrigin> cargoShapes() {
    Map<P4kCargoShape, P4kValueOrigin> shapes = new HashMap<>();
    for (Definition definition : definitions.values()) {
      P4kCargoShape shape = definition.occupancy().value();
      if (shape != null) {
        shapes.merge(shape, definition.occupancy().origin(), P4kReducedItems::readable);
      }
    }
    return shapes;
  }

  /**
   * Picks the more open of two statements of one shape.
   *
   * @param stored the origin of the statements read so far
   * @param next the origin of the next statement
   * @return {@link P4kValueOrigin#UNENCRYPTED} when either is
   */
  @NotNull
  private static P4kValueOrigin readable(
      @NotNull P4kValueOrigin stored, @NotNull P4kValueOrigin next) {
    return stored == P4kValueOrigin.UNENCRYPTED ? stored : next;
  }

  /**
   * Reads the space a cargo item takes in a cargo grid from its attachment.
   *
   * @param attachment the attachment component's cell, or {@code null}
   * @return the shape with the stricter origin of the volume and dimension cells; the absent value
   *     when the attachment states no positive volume with readable dimensions
   */
  @NotNull
  private static P4kSourced<P4kCargoShape> occupancy(@Nullable JsonNode attachment) {
    JsonNode volume = P4kReducedCells.child(attachment, "inventoryOccupancyVolume");
    JsonNode dimensions = P4kReducedCells.child(attachment, "inventoryOccupancyDimensions");
    Double scu = P4kReducedCargoUnits.scu(volume);
    P4kCargoBox box = P4kCargoBox.read(dimensions);
    if (scu == null || scu <= 0 || box == null) {
      return P4kSourced.absent();
    }
    return new P4kSourced<>(
        new P4kCargoShape(scu, box),
        P4kReducedCells.strictest(volume).and(P4kReducedCells.strictest(dimensions)));
  }

  /**
   * Splits an attachment's two tag texts into its tags.
   *
   * @param tags the text of the tags the item carries
   * @param requiredTags the text of the tags the item requires
   * @return the tags with the stricter origin of the two texts, or {@code null} when either text is
   *     absent
   */
  @Nullable
  private static P4kItemTags tags(
      @NotNull P4kSourced<String> tags, @NotNull P4kSourced<String> requiredTags) {
    String carried = tags.value();
    String required = requiredTags.value();
    if (carried == null || required == null) {
      return null;
    }
    return new P4kItemTags(
        split(carried), split(required), tags.origin().and(requiredTags.origin()));
  }

  /**
   * Splits a tag text at its whitespace.
   *
   * @param text the text, e.g. {@code VNCL LaserCannon flightReady}
   * @return the distinct tags in text order, empty for a blank text
   */
  @NotNull
  private static List<String> split(@NotNull String text) {
    return TAG_SEPARATOR
        .splitAsStream(text.strip())
        .filter(tag -> !tag.isEmpty())
        .distinct()
        .toList();
  }
}
