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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemLoadoutValues;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemTags;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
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
   * @param recordIndex the record index, which tells the item from a ship sharing its GUID
   * @param className the record name
   * @param recordPath the record path
   * @param identityOrigin the origin of the GUID, the record name and the record path
   * @param itemClass the item class
   * @param playability the playability
   * @param defaultMounts the default mounts per vehicle, or {@code null}
   */
  private record Item(
      @Nullable String guid,
      @Nullable Long recordIndex,
      @Nullable String className,
      @Nullable String recordPath,
      @NotNull P4kValueOrigin identityOrigin,
      @NotNull P4kSourced<String> itemClass,
      @NotNull P4kSourced<String> playability,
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
   * @param tags the attachment's tags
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
      @NotNull P4kSourced<P4kItemTags> tags,
      @NotNull P4kSourced<P4kCargoShape> occupancy) {

    /**
     * The definition of an item the catalogue lists none of.
     *
     * @param gap why it is missing
     * @return the missing definition
     */
    @NotNull
    private static Definition missing(@NotNull P4kGap gap) {
      return new Definition(
          P4kSourced.missing(gap),
          P4kSourced.missing(gap),
          P4kSourced.missing(gap),
          P4kSourced.missing(gap),
          P4kSourced.missing(gap),
          P4kSourced.missing(gap),
          P4kSourced.missing(gap),
          P4kSourced.missing(gap),
          P4kSourced.missing(gap == P4kGap.UNREADABLE ? gap : P4kGap.UNKNOWN),
          P4kSourced.missing(gap));
    }
  }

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
              P4kReducedCells.whole(row.get("recordIndex")),
              P4kReducedCells.text(row.get("className")),
              P4kReducedCells.text(row.get("recordPath")),
              P4kReducedCells.identityOrigin(row),
              P4kReducedCells.sourcedText(row.get("itemClass")),
              P4kReducedCells.sourcedText(row.get("playability")),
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
   * @param itemPorts the port definitions by owner record
   * @param complete whether the catalogue lists the definition of every item
   * @param loadoutValues reads the values a ship loadout adds up, by item GUID
   * @return the items
   */
  @NotNull
  List<P4kItemDto> build(
      @NotNull P4kReducedTexts texts,
      @NotNull P4kReducedItemStats stats,
      @NotNull P4kReducedFuelTanks fuelTanks,
      @NotNull P4kReducedMiningLasers miningLasers,
      @NotNull P4kReducedItemPorts itemPorts,
      boolean complete,
      @NotNull Function<String, P4kItemLoadoutValues> loadoutValues) {
    Definition undefined = Definition.missing(complete ? P4kGap.UNSTATED : P4kGap.UNKNOWN);
    List<P4kItemDto> out = new ArrayList<>(items.size());
    for (Item item : items) {
      Definition definition =
          item.guid() == null ? undefined : definitions.getOrDefault(item.guid(), undefined);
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
              item.guid() == null ? null : stats.build(item.guid(), definition.type()),
              item.defaultMounts(),
              item.guid() == null ? null : fuelTanks.capacity(item.guid()),
              definition.tags(),
              item.guid() == null ? null : miningLasers.laser(item.guid()),
              item.guid() == null ? null : stats.facts(item.guid()),
              itemPorts.ports(item.guid(), item.recordIndex(), texts),
              item.guid() == null ? P4kItemLoadoutValues.NONE : loadoutValues.apply(item.guid())));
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
    JsonNode components = row.get("components");
    boolean untold = P4kReducedCells.isNoList(components);
    for (JsonNode component : P4kReducedCells.list(components)) {
      String kind = P4kReducedCells.text(component.get("kind"));
      if (attachment == null && "attachment".equals(kind)) {
        attachment = component.get("value");
      } else if (physics == null && "physics".equals(kind)) {
        physics = component.get("value");
      }
      untold = untold || kind == null;
    }
    if (attachment == null && untold) {
      return Definition.missing(P4kGap.UNREADABLE);
    }
    JsonNode localization = P4kReducedCells.child(attachment, "localization");
    return new Definition(
        P4kReducedCells.sourcedIn(attachment, "itemType", P4kReducedCells::sourcedText),
        P4kReducedCells.sourcedIn(attachment, "itemSubtype", P4kReducedCells::sourcedText),
        P4kReducedCells.sourcedIn(attachment, "size", P4kReducedCells::sourcedInteger),
        P4kReducedCells.sourcedIn(attachment, "grade", P4kReducedCells::sourcedInteger),
        P4kReducedCells.sourcedIn(attachment, "manufacturer", P4kReducedCells::sourcedLink),
        text(attachment, localization, "name"),
        text(attachment, localization, "description"),
        physics == null && untold
            ? P4kSourced.missing(P4kGap.UNREADABLE)
            : P4kReducedCells.sourcedIn(physics, "mass", P4kReducedCells::sourcedNumber),
        tags(
            P4kReducedCells.sourcedIn(attachment, "tags", P4kReducedCells::sourcedText),
            P4kReducedCells.sourcedIn(attachment, "requiredTags", P4kReducedCells::sourcedText)),
        occupancy(attachment));
  }

  /**
   * Reads the id of a text an attachment names.
   *
   * @param attachment the attachment's cell, or {@code null}
   * @param localization the cell of its texts
   * @param name the text's field
   * @return the id; without one, the gap of the first cell on the way that holds none
   */
  @NotNull
  private static P4kSourced<String> text(
      @Nullable JsonNode attachment, @NotNull JsonNode localization, @NotNull String name) {
    return P4kReducedCells.value(attachment).isObject()
        ? P4kReducedCells.sourcedIn(localization, name, P4kReducedCells::sourcedText)
        : P4kSourced.missing(P4kReducedCells.gap(attachment));
  }

  /**
   * Picks the freight containers from the space the cargo items take in a cargo grid (REQ-P4K-104).
   *
   * @return one shape per container size with its origin, as {@link P4kCargoContainers#of} picks
   *     them; {@link P4kGap#UNREADABLE} when the space of one item cannot be read, the absent value
   *     when no item is a container
   */
  @NotNull
  P4kSourced<Map<P4kCargoShape, P4kValueOrigin>> containerShapes() {
    List<P4kSourced<P4kCargoShape>> occupancies =
        definitions.values().stream().map(Definition::occupancy).toList();
    if (occupancies.stream().anyMatch(P4kSourced::keepsStored)) {
      return P4kSourced.missing(P4kGap.UNREADABLE);
    }
    Map<P4kCargoShape, P4kValueOrigin> shapes = P4kCargoContainers.of(occupancies);
    return P4kSourced.of(shapes.isEmpty() ? null : shapes, P4kValueOrigin.UNENCRYPTED);
  }

  /**
   * Reads the space a cargo item takes in a cargo grid from its attachment.
   *
   * @param attachment the attachment component's cell, or {@code null}
   * @return the shape with the stricter origin of the volume and dimension cells; the absent value
   *     when the attachment states no positive volume or no dimensions, {@link P4kGap#UNREADABLE}
   *     when it states one of them in another form
   */
  @NotNull
  private static P4kSourced<P4kCargoShape> occupancy(@Nullable JsonNode attachment) {
    JsonNode volume = P4kReducedCells.child(attachment, "inventoryOccupancyVolume");
    JsonNode dimensions = P4kReducedCells.child(attachment, "inventoryOccupancyDimensions");
    Double scu = P4kReducedCargoUnits.scu(volume);
    if ((scu == null && P4kReducedCargoUnits.gap(volume) == P4kGap.UNREADABLE)
        || P4kReducedCells.isUnusable(dimensions, P4kCargoBox::read)) {
      return P4kSourced.missing(P4kGap.UNREADABLE);
    }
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
   * @return the tags with the stricter origin of the two texts; without either text {@link
   *     P4kGap#UNREADABLE} when one cannot be read, else {@link P4kGap#UNKNOWN}
   */
  @NotNull
  private static P4kSourced<P4kItemTags> tags(
      @NotNull P4kSourced<String> tags, @NotNull P4kSourced<String> requiredTags) {
    String carried = tags.value();
    String required = requiredTags.value();
    if (carried == null || required == null) {
      boolean unreadable =
          tags.gap() == P4kGap.UNREADABLE || requiredTags.gap() == P4kGap.UNREADABLE;
      return P4kSourced.missing(unreadable ? P4kGap.UNREADABLE : P4kGap.UNKNOWN);
    }
    P4kValueOrigin origin = tags.origin().and(requiredTags.origin());
    return new P4kSourced<>(
        new P4kItemTags(P4kReducedCells.tags(carried), P4kReducedCells.tags(required), origin),
        origin);
  }
}
