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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.MissingNode;

/**
 * Reads the value shapes of the reduced catalogue: sourced cells ({@code state}, {@code value},
 * {@code containsEncryptedSource}), numbers written as JSON numbers, decimal text or typed objects,
 * and record links that may dangle.
 */
final class P4kReducedCells {

  /** The field naming a sourced cell's state; only {@value #PRESENT} carries a value. */
  private static final String STATE = "state";

  /** The field holding a sourced cell's or a typed number's value. */
  private static final String VALUE = "value";

  /** The field telling whether a sourced cell's value came from an encrypted entry. */
  private static final String ENCRYPTED = "containsEncryptedSource";

  /** The map of a plain row that states each field's marker by JSON Pointer. */
  static final String FIELD_ORIGINS = "fieldOrigins";

  /** The field holding a typed float's value, {@code null} for a non-finite one. */
  private static final String FINITE = "finite";

  /** The field naming the kind of a typed float that is not finite. */
  private static final String NON_FINITE = "nonFinite";

  /** The field naming the type of a typed number or a tagged union. */
  private static final String TYPE = "type";

  /** The field holding a record link's GUID. */
  private static final String GUID = "guid";

  /** The end of the name of a field that holds a GUID. */
  private static final String GUID_SUFFIX = "Guid";

  /** The field telling whether a record link's target exists. */
  private static final String STATUS = "status";

  /** The {@code state} of a sourced cell that holds a value and the {@code status} of a link. */
  private static final String PRESENT = "present";

  /** The {@code status} of a link to a record the game does not have. */
  private static final String DANGLING = "dangling";

  /** The {@code state} of a sourced cell whose source leaves the value out. */
  private static final String ABSENT = "absent";

  /** The {@code state} of a sourced cell whose source explicitly stores no value. */
  private static final String NULL_STATE = "null";

  /** The {@code kind} of a tagged link that points at a record. */
  private static final String RECORD = "record";

  /** The field naming the kind of a tagged link. */
  private static final String KIND = "kind";

  /** What separates the tags of a tag text, such as an attachment's {@code tags}. */
  private static final Pattern TAG_SEPARATOR = Pattern.compile("\\s+");

  /** Non-instantiable holder of static helpers. */
  private P4kReducedCells() {}

  /**
   * Unwraps sourced cells down to their value; any other node is returned as it is.
   *
   * @param node the node, or {@code null}
   * @return the value; a missing node for {@code null} and for a cell whose {@code state} is not
   *     {@code present}, whatever value it holds
   */
  @NotNull
  static JsonNode value(@Nullable JsonNode node) {
    JsonNode current = node == null ? MissingNode.getInstance() : node;
    while (isCell(current)) {
      if (!PRESENT.equals(current.path(STATE).stringValue())) {
        return MissingNode.getInstance();
      }
      current = current.path(VALUE);
    }
    return current;
  }

  /**
   * Returns a field of a node after unwrapping the node and the field.
   *
   * @param node the node, or {@code null}
   * @param name the field name
   * @return the field's value, a missing node when absent
   */
  @NotNull
  static JsonNode field(@Nullable JsonNode node, @NotNull String name) {
    return value(child(node, name));
  }

  /**
   * Returns a field of a node after unwrapping the node; the field stays wrapped, so its origin can
   * be read.
   *
   * @param node the node, or {@code null}
   * @param name the field name
   * @return the field as stored, a missing node when absent
   */
  @NotNull
  static JsonNode child(@Nullable JsonNode node, @NotNull String name) {
    return value(node).path(name);
  }

  /**
   * Reads a number in a sourced container with the stricter origin of the number and the container.
   *
   * @param container the container's cell, or {@code null}
   * @param name the number's field
   * @return the number; without one, the gap of the container or of the number
   */
  @NotNull
  static P4kSourced<Double> sourcedNumberIn(@Nullable JsonNode container, @NotNull String name) {
    return sourcedIn(container, name, P4kReducedCells::sourcedNumber).and(origin(container));
  }

  /**
   * Reads a field of a container that may hold none.
   *
   * @param container the container's node, or {@code null}
   * @param name the field
   * @param reader reads the field's node
   * @param <T> the value type
   * @return the field's value with its own origin; the gap of the container when it holds no object
   */
  @NotNull
  static <T> P4kSourced<T> sourcedIn(
      @Nullable JsonNode container,
      @NotNull String name,
      @NotNull Function<JsonNode, P4kSourced<T>> reader) {
    return value(container).isObject()
        ? reader.apply(child(container, name))
        : P4kSourced.missing(gap(container));
  }

  /**
   * Reads a field of a plain row with the origin the row's {@code fieldOrigins} map states for it.
   *
   * @param row the row
   * @param field the field
   * @param reader reads the field's node
   * @param <T> the value type
   * @return the value with its origin; without one, the field's gap
   */
  @NotNull
  static <T> P4kSourced<T> sourcedField(
      @NotNull JsonNode row,
      @NotNull String field,
      @NotNull Function<JsonNode, P4kSourced<T>> reader) {
    return withFieldOrigin(reader.apply(row.path(field)), row, "/" + field);
  }

  /**
   * Gives a value the origin a plain row's {@code fieldOrigins} map states for it.
   *
   * @param read the value
   * @param row the row
   * @param pointer the JSON Pointer of the value's field
   * @param <T> the value type
   * @return the value with its origin, {@link P4kGap#UNREADABLE} when its marker cannot be read; a
   *     missing value unchanged
   */
  @NotNull
  static <T> P4kSourced<T> withFieldOrigin(
      @NotNull P4kSourced<T> read, @NotNull JsonNode row, @NotNull String pointer) {
    if (read.value() == null) {
      return read;
    }
    return isFieldOriginUnreadable(row, pointer)
        ? P4kSourced.missing(P4kGap.UNREADABLE)
        : new P4kSourced<>(read.value(), fieldOrigin(row, pointer));
  }

  /**
   * Whether a plain row states the marker of one of its fields in a form nobody can read.
   *
   * @param row the row
   * @param pointer the JSON Pointer of the field
   * @return {@code false} for a readable marker and for a field without one
   */
  static boolean isFieldOriginUnreadable(@NotNull JsonNode row, @NotNull String pointer) {
    JsonNode origins = row.get(FIELD_ORIGINS);
    JsonNode marker = child(origins, pointer);
    return isNoObject(origins) || isNoObject(marker) || isMarkerUnreadable(marker);
  }

  /**
   * Gives a value the origin the plain object around it states.
   *
   * @param read the value
   * @param object the object
   * @param <T> the value type
   * @return the value with its origin, {@link P4kGap#UNREADABLE} when the marker cannot be read; a
   *     missing value unchanged
   */
  @NotNull
  static <T> P4kSourced<T> withOriginOf(@NotNull P4kSourced<T> read, @NotNull JsonNode object) {
    if (read.value() == null) {
      return read;
    }
    return isMarkerUnreadable(object)
        ? P4kSourced.missing(P4kGap.UNREADABLE)
        : new P4kSourced<>(read.value(), P4kValueOrigin.ofMarker(marker(object)));
  }

  private static boolean isMarkerUnreadable(@NotNull JsonNode object) {
    return isUnusable(object.path(ENCRYPTED), P4kReducedCells::bool);
  }

  /**
   * Whether a cell holds something other than a record link.
   *
   * @param node the cell, or {@code null}
   * @return {@code false} for a link with a GUID, a dangling link, a non-record tag and a value the
   *     source leaves out
   */
  static boolean isNoLink(@Nullable JsonNode node) {
    return gap(node) == P4kGap.UNREADABLE && link(node) == null && !namesNoRecord(node);
  }

  /**
   * Whether a link says itself that it leads to no record.
   *
   * @param node the node, or {@code null}
   * @return {@code true} for a link whose {@code status} is {@code dangling}, one that states no
   *     GUID and no status, and a tag of a kind that names no record
   */
  private static boolean namesNoRecord(@Nullable JsonNode node) {
    JsonNode value = value(node);
    if (!value.isObject()) {
      return false;
    }
    JsonNode kind = value.path(KIND);
    if (kind.isString()) {
      return P4kReducedWords.UNLINKED.contains(kind.stringValue())
          || (RECORD.equals(kind.stringValue())
              && (gap(value.get(VALUE)) == P4kGap.UNSTATED || namesNoRecord(value.get(VALUE))));
    }
    JsonNode status = value.path(STATUS);
    return status.isString()
        ? DANGLING.equals(status.stringValue())
        : status.isMissingNode() && gap(value.get(GUID)) == P4kGap.UNSTATED;
  }

  /**
   * Tells why a node states no value: a cell in the state {@code absent} or {@code null} and an
   * explicit JSON {@code null} leave it out, a cell in another state and a value of another type
   * cannot be read, and about a field its row lacks the catalogue does not tell.
   *
   * @param node the node without a readable value, or {@code null}
   * @return the gap
   */
  @NotNull
  static P4kGap gap(@Nullable JsonNode node) {
    JsonNode current = node;
    while (current != null && isCell(current)) {
      if (isUnstated(current)) {
        return P4kGap.UNSTATED;
      }
      if (!PRESENT.equals(current.path(STATE).stringValue())) {
        return P4kGap.UNREADABLE;
      }
      current = current.path(VALUE);
    }
    if (current == null || current.isMissingNode()) {
      return P4kGap.UNKNOWN;
    }
    return current.isNull() ? P4kGap.UNSTATED : P4kGap.UNREADABLE;
  }

  /**
   * Lists the cells of a subtree the catalogue cannot read; a text under a field named for a GUID
   * that is none and a typed number without digits count as one.
   *
   * @param node the subtree's root, or {@code null}
   * @param path the root's path
   * @return the paths of the cells in another state than {@code present}, {@code absent} and {@code
   *     null}, the elements of an array under the array's path
   */
  @NotNull
  static Set<String> unreadable(@Nullable JsonNode node, @NotNull String path) {
    Set<String> paths = new TreeSet<>();
    collectUnreadable(node, path, false, paths);
    return paths;
  }

  /**
   * Lists the cells {@link #unreadable} finds, each element of an array under its own index.
   *
   * @param node the subtree's root, or {@code null}
   * @param path the root's path
   * @return the paths, such as {@code [2].amount}
   */
  @NotNull
  static Set<String> unreadablePlaces(@Nullable JsonNode node, @NotNull String path) {
    Set<String> paths = new TreeSet<>();
    collectUnreadable(node, path, true, paths);
    return paths;
  }

  /**
   * Whether a path of {@link #unreadable} is another one or leads below it.
   *
   * @param path the path
   * @param outer the other path
   * @return {@code true} when it is
   */
  static boolean isWithin(@NotNull String path, @NotNull String outer) {
    return path.equals(outer) || path.startsWith(outer + '.');
  }

  private static void collectUnreadable(
      @Nullable JsonNode node, @NotNull String path, boolean indexed, @NotNull Set<String> paths) {
    if (node == null) {
      return;
    }
    if (isCell(node) && !PRESENT.equals(node.path(STATE).stringValue())) {
      if (!isUnstated(node)) {
        paths.add(path);
      }
    } else if (isCell(node)) {
      collectUnreadable(node.get(VALUE), path, indexed, paths);
    } else if (node.isArray()) {
      for (int index = 0; index < node.size(); index++) {
        collectUnreadable(
            node.get(index), indexed ? path + '[' + index + ']' : path, indexed, paths);
      }
    } else if (isBrokenNumber(node)) {
      paths.add(path);
    } else {
      node.properties()
          .forEach(field -> {
            String inner = indexed && path.isEmpty() ? field.getKey() : path + '.' + field.getKey();
            if (isBrokenGuid(field.getKey(), field.getValue())) {
              paths.add(inner);
            }
            collectUnreadable(field.getValue(), inner, indexed, paths);
          });
    }
  }

  /**
   * Returns why several values together are missing.
   *
   * @param one the gap of one of them
   * @param other the gap of another one
   * @return the one that says most: a value that cannot be read before one that is not told of and
   *     one the source leaves out
   */
  @NotNull
  static P4kGap joined(@NotNull P4kGap one, @NotNull P4kGap other) {
    return one == P4kGap.UNREADABLE || other == P4kGap.UNSTATED ? one : other;
  }

  /**
   * Whether a cell holds something the import cannot use: a value the catalogue cannot read, or one
   * its reader refuses, such as a number that is not finite.
   *
   * @param node the cell, or {@code null}
   * @param reader reads the value, {@code null} when it has another form
   * @return {@code false} for a usable value and for one the source leaves out
   */
  static boolean isUnusable(@Nullable JsonNode node, @NotNull Function<JsonNode, ?> reader) {
    return gap(node) == P4kGap.UNREADABLE && reader.apply(node) == null;
  }

  /**
   * Whether a cell holds something other than an object.
   *
   * @param node the cell, or {@code null}
   * @return {@code false} for an object and for a value the source leaves out
   */
  static boolean isNoObject(@Nullable JsonNode node) {
    return isUnusable(node, cell -> value(cell).isObject() ? cell : null);
  }

  /**
   * Whether a cell holds something other than a list.
   *
   * @param node the cell, or {@code null}
   * @return {@code false} for a list and for a value the source leaves out
   */
  static boolean isNoList(@Nullable JsonNode node) {
    return isUnusable(node, cell -> value(cell).isArray() ? cell : null);
  }

  private static boolean isBrokenNumber(@NotNull JsonNode node) {
    return node.path(TYPE).isString() && isUnusable(node.get(FINITE), P4kReducedCells::number);
  }

  /**
   * Whether a value is a typed number that is not finite.
   *
   * @param value the unwrapped value
   * @return {@code true} for a typed number that states no digits
   */
  static boolean isNonFiniteNumber(@NotNull JsonNode value) {
    return text(value.get(NON_FINITE)) != null
        || (value.has(FINITE) && gap(value.get(FINITE)) == P4kGap.UNSTATED);
  }

  private static boolean isBrokenGuid(@NotNull String field, @NotNull JsonNode node) {
    if (!field.equals(GUID) && !field.endsWith(GUID_SUFFIX)) {
      return false;
    }
    String text = text(node);
    return text != null && guidText(text) == null;
  }

  /**
   * Returns the origin of a value: the marker of the innermost sourced cell that holds it
   * (REQ-P4K-085).
   *
   * @param node the node holding the value, or {@code null}
   * @return {@link P4kValueOrigin#UNENCRYPTED} when that cell states {@code
   *     containsEncryptedSource: false}; {@link P4kValueOrigin#ENCRYPTED} for any other marker and
   *     for a node that is no sourced cell
   */
  @NotNull
  static P4kValueOrigin origin(@Nullable JsonNode node) {
    if (node == null || !isCell(node)) {
      return P4kValueOrigin.ENCRYPTED;
    }
    JsonNode innermost = node;
    while (isCell(innermost.path(VALUE))) {
      innermost = innermost.path(VALUE);
    }
    return P4kValueOrigin.ofMarker(marker(innermost));
  }

  /**
   * Returns the origin of a record's identity.
   *
   * @param row the row naming the record by {@code guid}, {@code className} and {@code recordPath}
   * @return the strictest origin of the three
   */
  @NotNull
  static P4kValueOrigin identityOrigin(@NotNull JsonNode row) {
    return origin(row.get("guid"))
        .and(origin(row.get("className")))
        .and(origin(row.get("recordPath")));
  }

  /**
   * Returns the strictest origin of every sourced cell in a subtree, the origin of any value built
   * from it.
   *
   * @param node the subtree's root, or {@code null}
   * @return {@link P4kValueOrigin#UNENCRYPTED} when the subtree holds sourced cells and each states
   *     {@code containsEncryptedSource: false}, else {@link P4kValueOrigin#ENCRYPTED}
   */
  @NotNull
  static P4kValueOrigin strictest(@Nullable JsonNode node) {
    if (node == null) {
      return P4kValueOrigin.ENCRYPTED;
    }
    Deque<JsonNode> open = new ArrayDeque<>();
    open.push(node);
    boolean marked = false;
    while (!open.isEmpty()) {
      JsonNode current = open.pop();
      if (isCell(current)) {
        if (!Boolean.FALSE.equals(marker(current))) {
          return P4kValueOrigin.ENCRYPTED;
        }
        marked = true;
      }
      if (current.isObject() || current.isArray()) {
        current.values().forEach(open::push);
      }
    }
    return marked ? P4kValueOrigin.UNENCRYPTED : P4kValueOrigin.ENCRYPTED;
  }

  /**
   * Reads a text value with its origin.
   *
   * @param node the node, or {@code null}
   * @return the text and the origin of its cell; the absent value when the value is no string
   */
  @NotNull
  static P4kSourced<String> sourcedText(@Nullable JsonNode node) {
    return sourced(text(node), node);
  }

  /**
   * Reads a GUID with its origin.
   *
   * @param node the node, or {@code null}
   * @return the GUID as the catalogue writes it and the origin of its cell; {@link
   *     P4kGap#UNREADABLE} for a text that is no GUID
   */
  @NotNull
  static P4kSourced<String> sourcedGuid(@Nullable JsonNode node) {
    return sourcedText(node).map(P4kReducedCells::guidText);
  }

  /**
   * Reads the text id of a localised value, {@code {type: localized, reference: <id>}}, with the
   * origin of its cell.
   *
   * @param node the node, or {@code null}
   * @return the id and the origin of its cell; the absent value when the value names no reference
   */
  @NotNull
  static P4kSourced<String> sourcedReference(@Nullable JsonNode node) {
    return sourced(text(child(node, "reference")), node);
  }

  /**
   * Reads a number with its origin, in the forms {@link #number} accepts.
   *
   * @param node the node, or {@code null}
   * @return the number and the origin of its cell; the absent value when there is no finite number
   */
  @NotNull
  static P4kSourced<Double> sourcedNumber(@Nullable JsonNode node) {
    return sourced(number(node), node);
  }

  /**
   * Reads a whole number that fits an {@code int}, with its origin.
   *
   * @param node the node, or {@code null}
   * @return the number and the origin of its cell; the absent value when there is none
   */
  @NotNull
  static P4kSourced<Integer> sourcedInteger(@Nullable JsonNode node) {
    return sourced(integer(node), node);
  }

  /**
   * Reads a whole number with its origin, in the forms {@link #whole} accepts.
   *
   * @param node the node, or {@code null}
   * @return the number and the origin of its cell; the absent value when there is none
   */
  @NotNull
  static P4kSourced<Long> sourcedWhole(@Nullable JsonNode node) {
    return sourced(whole(node), node);
  }

  /**
   * Reads the origin a row's {@code fieldOrigins} map states for one field, the form p4kx writes
   * for a row whose values are plain JSON.
   *
   * @param row the row
   * @param pointer the JSON Pointer of the field, e.g. {@code /itemGuid}
   * @return {@link P4kValueOrigin#UNENCRYPTED} when the entry states {@code
   *     containsEncryptedSource: false}; {@link P4kValueOrigin#ENCRYPTED} for any other marker and
   *     for a field without an entry
   */
  @NotNull
  static P4kValueOrigin fieldOrigin(@NotNull JsonNode row, @NotNull String pointer) {
    JsonNode marker = row.path(FIELD_ORIGINS).path(pointer).path(ENCRYPTED);
    return P4kValueOrigin.ofMarker(marker.isBoolean() ? marker.booleanValue() : null);
  }

  /**
   * Reads a boolean with its origin.
   *
   * @param node the node, or {@code null}
   * @return the boolean and the origin of its cell; the absent value when the value is no boolean
   */
  @NotNull
  static P4kSourced<Boolean> sourcedBool(@Nullable JsonNode node) {
    return sourced(bool(node), node);
  }

  /**
   * Reads the GUID of a record link with its origin, in the forms {@link #link} accepts.
   *
   * @param node the node, or {@code null}
   * @return the GUID and the origin of the cell holding it; the absent value for no link and a
   *     non-record tag, {@link P4kGap#DANGLING} for a dangling link, {@link P4kGap#UNREADABLE} for
   *     a value of another form
   */
  @NotNull
  static P4kSourced<String> sourcedLink(@Nullable JsonNode node) {
    JsonNode guid = linkGuid(node);
    if (guid != null) {
      return sourcedGuid(guid);
    }
    if (isDangling(node)) {
      return P4kSourced.missing(P4kGap.DANGLING);
    }
    return isNoLink(node) || !value(node).isObject()
        ? P4kSourced.missing(gap(node))
        : P4kSourced.absent();
  }

  /**
   * Reads the name of a linked record, the last segment of its path, with the stricter origin of
   * the path and the link.
   *
   * @param node the link, or {@code null}
   * @return the record name; the absent value for no link and a dangling link
   */
  @NotNull
  static P4kSourced<String> sourcedLinkName(@Nullable JsonNode node) {
    P4kSourced<String> link = sourcedLink(node);
    return link.value() == null
        ? link
        : sourcedText(child(node, "recordPath"))
            .map(path -> path.substring(path.lastIndexOf('/') + 1))
            .and(origin(node));
  }

  /**
   * Pairs a value with the origin of the node it was read from.
   *
   * @param value the value, or {@code null}
   * @param node the node the value was read from
   * @param <T> the value type
   * @return the value with its origin, a missing value with the node's gap for {@code null}
   */
  @NotNull
  private static <T> P4kSourced<T> sourced(@Nullable T value, @Nullable JsonNode node) {
    return value == null ? P4kSourced.missing(gap(node)) : new P4kSourced<>(value, origin(node));
  }

  /**
   * Reads the {@code containsEncryptedSource} marker of an object.
   *
   * @param cell the sourced cell or marked object
   * @return the marker, or {@code null} when it is {@code null} or not a boolean
   */
  @Nullable
  private static Boolean marker(@NotNull JsonNode cell) {
    JsonNode marker = cell.path(ENCRYPTED);
    return marker.isBoolean() ? marker.booleanValue() : null;
  }

  /**
   * Whether a node is a sourced cell whose value came from an encrypted entry.
   *
   * @param node the node, or {@code null}
   * @return {@code true} when the cell states {@code containsEncryptedSource: true}
   */
  static boolean encrypted(@Nullable JsonNode node) {
    return node != null && isCell(node) && node.path(ENCRYPTED).booleanValue(false);
  }

  /**
   * Reads a text value.
   *
   * @param node the node, or {@code null}
   * @return the text, or {@code null} when the value is no string or holds the character U+0000,
   *     which PostgreSQL stores in no column
   */
  @Nullable
  static String text(@Nullable JsonNode node) {
    JsonNode value = value(node);
    return value.isString() && value.stringValue().indexOf('\0') < 0 ? value.stringValue() : null;
  }

  /**
   * Reads a GUID.
   *
   * @param node the node, or {@code null}
   * @return the GUID as the catalogue writes it, or {@code null} when the value is none
   */
  @Nullable
  static String guid(@Nullable JsonNode node) {
    String text = text(node);
    return text == null ? null : guidText(text);
  }

  @Nullable
  private static String guidText(@NotNull String text) {
    return P4kGuids.parse(text) == null ? null : text;
  }

  /**
   * Reads a boolean value.
   *
   * @param node the node, or {@code null}
   * @return the boolean, or {@code null} when the value is no boolean
   */
  @Nullable
  static Boolean bool(@Nullable JsonNode node) {
    JsonNode value = value(node);
    return value.isBoolean() ? value.booleanValue() : null;
  }

  /**
   * Reads a number written as a JSON number, as decimal text or as a typed object ({@code {type,
   * value}} or {@code {type, finite}}).
   *
   * @param node the node, or {@code null}
   * @return the number, or {@code null} when absent, non-finite, beyond the range of a {@code
   *     double} or not a number
   */
  @Nullable
  static Double number(@Nullable JsonNode node) {
    JsonNode value = numeral(node);
    if (value.isNumber()) {
      OptionalDouble number = value.doubleValueOpt();
      return number.isPresent() ? finite(number.getAsDouble()) : null;
    }
    try {
      return value.isString() ? finite(new BigDecimal(value.stringValue()).doubleValue()) : null;
    } catch (NumberFormatException _) {
      return null;
    }
  }

  /**
   * Keeps a finite number.
   *
   * @param number the number
   * @return the number, or {@code null} when it is infinite or not a number
   */
  @Nullable
  private static Double finite(double number) {
    return Double.isFinite(number) ? number : null;
  }

  /**
   * Reads a whole number that fits an {@code int}.
   *
   * @param node the node, or {@code null}
   * @return the number, or {@code null} when absent, fractional or out of range
   */
  @Nullable
  static Integer integer(@Nullable JsonNode node) {
    Long whole = whole(node);
    return whole == null || whole != whole.intValue() ? null : whole.intValue();
  }

  /**
   * Reads a whole number, digit by digit.
   *
   * @param node the node, or {@code null}
   * @return the number, or {@code null} when absent, fractional or out of range
   */
  @Nullable
  static Long whole(@Nullable JsonNode node) {
    BigDecimal decimal = decimal(node);
    try {
      return decimal == null ? null : decimal.longValueExact();
    } catch (ArithmeticException _) {
      return null;
    }
  }

  /**
   * Reads a number in the forms {@link #number} accepts without losing a digit.
   *
   * @param node the node, or {@code null}
   * @return the number, or {@code null} when absent, non-finite or not a number
   */
  @Nullable
  private static BigDecimal decimal(@Nullable JsonNode node) {
    JsonNode value = numeral(node);
    if (value.isNumber()) {
      return value.decimalValueOpt().orElse(null);
    }
    try {
      return value.isString() ? new BigDecimal(value.stringValue()) : null;
    } catch (NumberFormatException _) {
      return null;
    }
  }

  /**
   * Unwraps a typed number down to its digits.
   *
   * @param node the node, or {@code null}
   * @return the JSON number or the text; the unwrapped node when it is no typed number
   */
  @NotNull
  private static JsonNode numeral(@Nullable JsonNode node) {
    JsonNode value = value(node);
    if (!value.isObject()) {
      return value;
    }
    if (value.has(FINITE)) {
      return numeral(value.get(FINITE));
    }
    return value.path(TYPE).isString() && value.has(VALUE) ? numeral(value.get(VALUE)) : value;
  }

  /**
   * Reads the GUID of a record link: a bare GUID text, a link object ({@code guid}, {@code status})
   * or a tagged link ({@code {kind: "record", value: link}}).
   *
   * @param node the node, or {@code null}
   * @return the GUID, or {@code null} for no link, a dangling link, a non-record tag and a text
   *     that is no GUID
   */
  @Nullable
  static String link(@Nullable JsonNode node) {
    return guid(linkGuid(node));
  }

  /**
   * Finds the node that holds the GUID of a record link, as stored.
   *
   * @param node the node, or {@code null}
   * @return the node holding the GUID text, or {@code null} for no link, a link of another status
   *     than {@code present} and a non-record tag
   */
  @Nullable
  private static JsonNode linkGuid(@Nullable JsonNode node) {
    JsonNode value = value(node);
    if (value.isString()) {
      return node;
    }
    if (!value.isObject()) {
      return null;
    }
    if (value.has(KIND)) {
      return RECORD.equals(value.path(KIND).stringValue(null)) ? linkGuid(value.get(VALUE)) : null;
    }
    return PRESENT.equals(value.path(STATUS).stringValue(PRESENT)) ? value.get(GUID) : null;
  }

  /**
   * Whether a record link names a record the game does not have.
   *
   * @param node the node, or {@code null}
   * @return {@code true} for a link whose status is {@code dangling}
   */
  private static boolean isDangling(@Nullable JsonNode node) {
    JsonNode value = value(node);
    if (value.has(KIND)) {
      return RECORD.equals(value.path(KIND).stringValue(null)) && isDangling(value.get(VALUE));
    }
    return DANGLING.equals(value.path(STATUS).stringValue(null));
  }

  /**
   * Reads the elements of an array value, each unwrapped.
   *
   * @param node the node, or {@code null}
   * @return the elements, empty when the value is no array
   */
  @NotNull
  static List<JsonNode> list(@Nullable JsonNode node) {
    JsonNode value = value(node);
    if (!value.isArray()) {
      return new ArrayList<>();
    }
    List<JsonNode> out = new ArrayList<>(value.size());
    value.values().forEach(element -> out.add(value(element)));
    return out;
  }

  /**
   * Reads the elements of an array value as stored, so each element's origin can be read.
   *
   * @param node the node, or {@code null}
   * @return the elements, each still wrapped in its cell; empty when the value is no array
   */
  @NotNull
  static List<JsonNode> elements(@Nullable JsonNode node) {
    JsonNode value = value(node);
    if (!value.isArray()) {
      return new ArrayList<>();
    }
    List<JsonNode> out = new ArrayList<>(value.size());
    value.values().forEach(out::add);
    return out;
  }

  /**
   * Splits a tag text at its whitespace.
   *
   * @param text the text, e.g. {@code VNCL LaserCannon flightReady}
   * @return the distinct tags in text order, empty for a blank text
   */
  @NotNull
  @Unmodifiable
  static List<String> tags(@NotNull String text) {
    return TAG_SEPARATOR
        .splitAsStream(text.strip())
        .filter(tag -> !tag.isEmpty())
        .distinct()
        .toList();
  }

  /**
   * Whether a node is a sourced cell whose source leaves the value out, as opposed to one the
   * catalogue cannot read.
   *
   * @param node the node, or {@code null}
   * @return {@code true} for a sourced cell in the state {@code absent}
   */
  static boolean isAbsentCell(@Nullable JsonNode node) {
    return node != null && isCell(node) && ABSENT.equals(node.path(STATE).stringValue());
  }

  /**
   * Whether a node is a sourced cell whose source leaves the value out or explicitly stores none,
   * as opposed to one the catalogue cannot read; a missing field is not such a cell.
   *
   * @param node the node, or {@code null}
   * @return {@code true} for a sourced cell in the state {@code absent} or {@code null}
   */
  static boolean isUnstated(@Nullable JsonNode node) {
    if (node == null || !isCell(node)) {
      return false;
    }
    String state = node.path(STATE).stringValue();
    return ABSENT.equals(state) || NULL_STATE.equals(state);
  }

  /**
   * Whether a node is a sourced cell.
   *
   * @param node the node
   * @return {@code true} for an object with a text {@code state} and a {@code
   *     containsEncryptedSource} field
   */
  static boolean isCell(@NotNull JsonNode node) {
    return node.isObject() && node.path(STATE).isString() && node.has(ENCRYPTED);
  }
}
