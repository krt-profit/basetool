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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemPort;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemPorts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPortTypeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Reads the ports each item's definition declares from {@code configurations.itemPorts}
 * (REQ-P4K-112). A row belongs to the item whose GUID and record index it names, so a ship sharing
 * an item's GUID keeps its own rows. A size, type or subtype is either typed or the original value:
 * a size must be a whole number of at least 0, a type or subtype a label or text that is no GUID;
 * any other value, and a missing name or ordinal, makes the item's reading unknown.
 */
final class P4kReducedItemPorts {

  /** The dataset this part reads. */
  static final String PORTS = "configurations.itemPorts";

  /** The container's ordinal, a field of the row. */
  private static final String CONTAINER = "componentOrdinal";

  /** The port's ordinal in its container. */
  private static final String ORDINAL = "portOrdinal";

  /** The port name. */
  private static final String NAME = "name";

  /** The text id of the port's display name. */
  private static final String DISPLAY_NAME = "displayName";

  /** The item types the port takes. */
  private static final String TYPES = "types";

  /** The smallest item size the port takes. */
  private static final String MIN_SIZE = "minSize";

  /** The largest item size the port takes. */
  private static final String MAX_SIZE = "maxSize";

  /** The port's flags text. */
  private static final String FLAGS = "flags";

  /** The tag text of the tags the port offers. */
  private static final String PORT_TAGS = "portTags";

  /** The tag text of the tags an item must carry. */
  private static final String REQUIRED_PORT_TAGS = "requiredPortTags";

  /** The field of the ports array, of the row and of each port's restrictions. */
  private static final String PORTS_FIELD = "ports";

  /** The field holding a port's restrictions; a plain object, no sourced cell. */
  private static final String RESTRICTIONS = "restrictions";

  /** The field of an original text value. */
  private static final String SOURCE_TEXT = "sourceText";

  /** The prefix of a flag the import drops. */
  private static final String FLAG_PREFIX = "$";

  /** Orders the ports of an item by container, then ordinal. */
  private static final Comparator<Pending> ORDER =
      Comparator.comparingInt(Pending::container).thenComparingInt(Pending::ordinal);

  /** The readings by owner record. */
  private final Map<Owner, Reading> readings = new HashMap<>();

  /**
   * Takes one row; a row without owner GUID or record index belongs to no item.
   *
   * @param row the row
   */
  void accept(@NotNull JsonNode row) {
    String guid = P4kReducedCells.text(row.get("ownerGuid"));
    Long recordIndex = P4kReducedCells.whole(row.get("ownerRecordIndex"));
    if (guid == null || recordIndex == null) {
      return;
    }
    readings.computeIfAbsent(new Owner(guid, recordIndex), _ -> new Reading()).accept(row);
  }

  /**
   * Returns the port definitions of an item, the display names resolved.
   *
   * @param guid the item's GUID, or {@code null}
   * @param recordIndex the item's record index, or {@code null}
   * @param texts the text tables
   * @return the ports, or {@code null} when the catalogue lists no row of the item; unreadable ones
   *     for an item without a record index
   */
  @Nullable
  P4kItemPorts ports(
      @Nullable String guid, @Nullable Long recordIndex, @NotNull P4kReducedTexts texts) {
    if (guid == null) {
      return null;
    }
    if (recordIndex == null) {
      return new P4kItemPorts(List.of(), Set.of("recordIndex"));
    }
    Reading reading = readings.get(new Owner(guid, recordIndex));
    return reading == null ? null : reading.build(texts);
  }

  /**
   * The record a row belongs to.
   *
   * @param guid the GUID
   * @param recordIndex the record index
   */
  private record Owner(@NotNull String guid, long recordIndex) {}

  /**
   * A port as read, before its display name is resolved.
   *
   * @param container the container's ordinal
   * @param ordinal the port's ordinal
   * @param name the port name
   * @param displayNameId the text id of the display name with its origin
   * @param minSize the smallest size, or {@code null}
   * @param maxSize the largest size, or {@code null}
   * @param types the item types
   * @param flags the flags without a leading {@code $}
   * @param portTags the tags the port offers
   * @param requiredTags the tags an item must carry
   * @param origin the strictest origin of the port's stored cells
   */
  private record Pending(
      int container,
      int ordinal,
      @NotNull String name,
      @NotNull P4kSourced<String> displayNameId,
      @Nullable Integer minSize,
      @Nullable Integer maxSize,
      @NotNull List<P4kPortTypeDto> types,
      @NotNull List<String> flags,
      @NotNull List<String> portTags,
      @NotNull List<String> requiredTags,
      @NotNull P4kValueOrigin origin) {

    /**
     * Resolves the display name; a text without a key names nothing and leaves the origin.
     *
     * @param texts the text tables
     * @return the port
     */
    @NotNull
    P4kItemPort resolve(@NotNull P4kReducedTexts texts) {
      P4kLocalisedText text = texts.resolve(displayNameId);
      P4kLocalisedText displayName = text == null || text.key() == null ? null : text;
      return new P4kItemPort(
          container,
          ordinal,
          name,
          displayName,
          minSize,
          maxSize,
          types,
          flags,
          portTags,
          requiredTags,
          displayName == null ? origin : origin.and(displayName.origin()));
    }
  }

  /** The ports of one owner and the fields of its rows that could not be read. */
  private static final class Reading {

    /** The ports read so far. */
    private final List<Pending> ports = new ArrayList<>();

    /** The container and ordinal of each port read so far. */
    private final Set<Long> places = new HashSet<>();

    /** The fields that could not be read. */
    private final Set<String> unreadable = new HashSet<>();

    /** Whether a port could not be placed, so no index of the list is certain. */
    private boolean unplaced;

    /**
     * Reads one row of the owner.
     *
     * @param row the row
     */
    private void accept(@NotNull JsonNode row) {
      JsonNode containerCell = row.get(CONTAINER);
      Integer container = P4kReducedCells.integer(containerCell);
      if (container == null || container < 0) {
        displace(CONTAINER);
        return;
      }
      JsonNode portsCell = row.get(PORTS_FIELD);
      if (P4kReducedCells.isUnstated(portsCell)) {
        return;
      }
      if (!P4kReducedCells.value(portsCell).isArray()) {
        displace(PORTS_FIELD);
        return;
      }
      P4kValueOrigin rowOrigin =
          P4kReducedCells.origin(containerCell).and(P4kReducedCells.origin(portsCell));
      for (JsonNode element : P4kReducedCells.elements(portsCell)) {
        Pending port = new PortFields(element, container).read(rowOrigin);
        if (port == null) {
          continue;
        }
        if (places.add(((long) container << Integer.SIZE) | port.ordinal())) {
          ports.add(port);
        } else {
          displace(ORDINAL);
        }
      }
    }

    /**
     * Records a field without which a port has no certain place.
     *
     * @param field the field
     */
    private void displace(@NotNull String field) {
      unplaced = true;
      unreadable.add(field);
    }

    /**
     * Builds the reading.
     *
     * @param texts the text tables
     * @return the ports in the order of container and ordinal, none when one has no certain place,
     *     with the unreadable fields, among them a display name the tables lack
     */
    @NotNull
    private P4kItemPorts build(@NotNull P4kReducedTexts texts) {
      List<P4kItemPort> placed =
          unplaced
              ? List.of()
              : ports.stream().sorted(ORDER).map(port -> port.resolve(texts)).toList();
      if (ports.stream()
          .map(port -> texts.resolve(port.displayNameId()))
          .anyMatch(P4kLocalisedText::isUnreadable)) {
        unreadable.add(DISPLAY_NAME);
      }
      return new P4kItemPorts(placed, unreadable);
    }

    /** Reads the fields of one port, gathering their origin and the fields it cannot read. */
    private final class PortFields {

      /** The port's cell. */
      private final JsonNode element;

      /** The port object. */
      private final JsonNode port;

      /** The port's restrictions. */
      private final JsonNode restrictions;

      /** The container's ordinal. */
      private final int container;

      /** The strictest origin of the cells read so far. */
      private P4kValueOrigin origin = P4kValueOrigin.UNENCRYPTED;

      /**
       * Binds the reader to a port.
       *
       * @param element the port's cell
       * @param container the container's ordinal
       */
      private PortFields(@NotNull JsonNode element, int container) {
        this.element = element;
        this.port = P4kReducedCells.value(element);
        this.restrictions = P4kReducedCells.value(port.get(RESTRICTIONS));
        this.container = container;
      }

      /**
       * Reads the port.
       *
       * @param rowOrigin the origin of the row's container ordinal and ports array
       * @return the port with the values that could be read, or {@code null} when its ordinal or
       *     its name could not
       */
      @Nullable
      private Pending read(@NotNull P4kValueOrigin rowOrigin) {
        if (!port.isObject() || !restrictions.isObject()) {
          displace(PORTS_FIELD);
          return null;
        }
        origin = rowOrigin.and(P4kReducedCells.origin(element));
        Integer ordinal = whole(port.get(ORDINAL), ORDINAL, false);
        String name = text(port.get(NAME));
        Integer minSize = whole(restrictions.get(MIN_SIZE), MIN_SIZE, true);
        Integer maxSize = whole(restrictions.get(MAX_SIZE), MAX_SIZE, true);
        List<P4kPortTypeDto> types = types(restrictions.get(TYPES));
        List<String> flags = tags(restrictions.get(FLAGS), FLAGS);
        List<String> portTags = tags(restrictions.get(PORT_TAGS), PORT_TAGS);
        List<String> requiredTags = tags(restrictions.get(REQUIRED_PORT_TAGS), REQUIRED_PORT_TAGS);
        P4kSourced<String> displayName = P4kReducedCells.sourcedText(port.get(DISPLAY_NAME));
        if (displayName.gap() == P4kGap.UNREADABLE) {
          fail(DISPLAY_NAME);
        }
        if (ordinal == null || name == null) {
          unplaced = true;
          return null;
        }
        return new Pending(
            container,
            ordinal,
            name,
            displayName,
            minSize,
            maxSize,
            types,
            flags.stream().map(Reading::withoutPrefix).distinct().toList(),
            portTags,
            requiredTags,
            origin);
      }

      /**
       * Reads a whole number of at least 0.
       *
       * @param cell the cell, or {@code null}
       * @param field the field, reported when the value cannot be read
       * @param optional whether an unstated cell means no value rather than an unreadable one
       * @return the number, or {@code null} when it is unstated or cannot be read
       */
      @Nullable
      private Integer whole(@Nullable JsonNode cell, @NotNull String field, boolean optional) {
        if (optional && P4kReducedCells.isUnstated(cell)) {
          return null;
        }
        Integer number = P4kReducedCells.integer(cell);
        if (number == null || number < 0) {
          fail(field);
          return null;
        }
        origin = origin.and(P4kReducedCells.strictest(cell));
        return number;
      }

      /**
       * Reads the port name.
       *
       * @param cell the cell, or {@code null}
       * @return the name, or {@code null} when it cannot be read
       */
      @Nullable
      private String text(@Nullable JsonNode cell) {
        String text = P4kReducedCells.text(cell);
        if (text == null) {
          fail(NAME);
          return null;
        }
        origin = origin.and(P4kReducedCells.strictest(cell));
        return text;
      }

      /**
       * Reads the item types the port takes; a type whose cell is unstated is left out.
       *
       * @param cell the {@code types} cell, or {@code null}
       * @return the types in catalogue order; empty when unstated or unreadable
       */
      @NotNull
      private List<P4kPortTypeDto> types(@Nullable JsonNode cell) {
        if (P4kReducedCells.isUnstated(cell)) {
          return List.of();
        }
        if (!P4kReducedCells.value(cell).isArray()) {
          fail(TYPES);
          return List.of();
        }
        origin = origin.and(P4kReducedCells.strictest(cell));
        List<P4kPortTypeDto> out = new ArrayList<>();
        for (JsonNode type : P4kReducedCells.list(cell)) {
          JsonNode typeCell = type.get("type");
          JsonNode subTypesCell = type.get("subTypes");
          if (!type.isObject() || subTypesCell == null) {
            fail(TYPES);
          } else if (!P4kReducedCells.isUnstated(typeCell)) {
            String label = label(typeCell);
            List<String> subTypes = subTypes(subTypesCell);
            if (label != null && subTypes != null) {
              out.add(new P4kPortTypeDto(label, subTypes));
            }
          }
        }
        return List.copyOf(out);
      }

      /**
       * Reads the subtypes of a type.
       *
       * @param cell the {@code subTypes} cell
       * @return the subtypes in catalogue order, empty when unstated; {@code null} when one cannot
       *     be read
       */
      @Nullable
      private List<String> subTypes(@NotNull JsonNode cell) {
        if (P4kReducedCells.isUnstated(cell)) {
          return new ArrayList<>();
        }
        if (!P4kReducedCells.value(cell).isArray()) {
          fail(TYPES);
          return null;
        }
        List<String> out = new ArrayList<>();
        for (JsonNode subType : P4kReducedCells.elements(cell)) {
          String label = label(subType);
          if (label == null) {
            return null;
          }
          out.add(label);
        }
        return out;
      }

      /**
       * Reads a type or subtype: a label or an original text that is no GUID.
       *
       * @param cell the cell, or {@code null}
       * @return the label, or {@code null} when it cannot be read
       */
      @Nullable
      private String label(@Nullable JsonNode cell) {
        JsonNode value = P4kReducedCells.value(cell);
        String label =
            value.isObject()
                ? P4kReducedCells.text(value.get(SOURCE_TEXT))
                : P4kReducedCells.text(value);
        if (label == null || label.isBlank() || P4kGuids.parse(label) != null) {
          fail(TYPES);
          return null;
        }
        return label;
      }

      /**
       * Reads a tag text; an unstated text holds no tags.
       *
       * @param cell the cell, or {@code null}
       * @param field the field, reported when the text cannot be read
       * @return the tags in text order without repeats
       */
      @NotNull
      private List<String> tags(@Nullable JsonNode cell, @NotNull String field) {
        if (P4kReducedCells.isUnstated(cell)) {
          return List.of();
        }
        String text = P4kReducedCells.text(cell);
        if (text == null) {
          fail(field);
          return List.of();
        }
        origin = origin.and(P4kReducedCells.strictest(cell));
        return P4kReducedCells.tags(text);
      }

      /**
       * Records a field that could not be read.
       *
       * @param field the field
       */
      private void fail(@NotNull String field) {
        unreadable.add(field);
      }
    }

    /**
     * Drops a flag's leading {@code $}.
     *
     * @param flag the flag as the catalogue spells it
     * @return the flag without the prefix
     */
    @NotNull
    private static String withoutPrefix(@NotNull String flag) {
      return flag.startsWith(FLAG_PREFIX) ? flag.substring(FLAG_PREFIX.length()) : flag;
    }
  }
}
