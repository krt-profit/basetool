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

import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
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

  /** The field holding a typed float's value, {@code null} for a non-finite one. */
  private static final String FINITE = "finite";

  /** The field naming the type of a typed number or a tagged union. */
  private static final String TYPE = "type";

  /** The field holding a record link's GUID. */
  private static final String GUID = "guid";

  /** The field telling whether a record link's target exists. */
  private static final String STATUS = "status";

  /** The {@code state} of a sourced cell that holds a value and the {@code status} of a link. */
  private static final String PRESENT = "present";

  /** The {@code kind} of a tagged link that points at a record. */
  private static final String RECORD = "record";

  /** The field naming the kind of a tagged link. */
  private static final String KIND = "kind";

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
    return value(value(node).path(name));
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
   * @return the text, or {@code null} when the value is no string
   */
  @Nullable
  static String text(@Nullable JsonNode node) {
    JsonNode value = value(node);
    return value.isString() ? value.stringValue() : null;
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
   * @return the number, or {@code null} when absent, non-finite or not a number
   */
  @Nullable
  static Double number(@Nullable JsonNode node) {
    JsonNode value = value(node);
    if (value.isNumber()) {
      return finite(value.doubleValue());
    }
    if (value.isString()) {
      try {
        return finite(Double.parseDouble(value.stringValue()));
      } catch (NumberFormatException _) {
        return null;
      }
    }
    if (value.isObject()) {
      if (value.has(FINITE)) {
        return number(value.get(FINITE));
      }
      if (value.path(TYPE).isString() && value.has(VALUE)) {
        return number(value.get(VALUE));
      }
    }
    return null;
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
   * Reads a whole number.
   *
   * @param node the node, or {@code null}
   * @return the number, or {@code null} when absent, fractional or out of range
   */
  @Nullable
  static Long whole(@Nullable JsonNode node) {
    JsonNode value = value(node);
    if (value.isIntegralNumber() && value.canConvertToLong()) {
      return value.longValue();
    }
    Double number = number(value);
    if (number == null || number != Math.rint(number) || Math.abs(number) >= 0x1p63) {
      return null;
    }
    return number.longValue();
  }

  /**
   * Reads the GUID of a record link: a bare GUID text, a link object ({@code guid}, {@code status})
   * or a tagged link ({@code {kind: "record", value: link}}).
   *
   * @param node the node, or {@code null}
   * @return the GUID, or {@code null} for no link, a dangling link and a non-record tag
   */
  @Nullable
  static String link(@Nullable JsonNode node) {
    JsonNode value = value(node);
    if (value.isString()) {
      return value.stringValue();
    }
    if (!value.isObject()) {
      return null;
    }
    if (value.has(KIND)) {
      return RECORD.equals(value.path(KIND).stringValue(null)) ? link(value.get(VALUE)) : null;
    }
    JsonNode status = value.path(STATUS);
    if (status.isString() && !PRESENT.equals(status.stringValue())) {
      return null;
    }
    return text(value.get(GUID));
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
      return List.of();
    }
    List<JsonNode> out = new ArrayList<>(value.size());
    value.values().forEach(element -> out.add(value(element)));
    return out;
  }

  /**
   * Reads an array of texts.
   *
   * @param node the node, or {@code null}
   * @return the texts in stored order, a non-text element read as {@code null}; {@code null} when
   *     the value is no array
   */
  @Nullable
  static List<String> texts(@Nullable JsonNode node) {
    if (!value(node).isArray()) {
      return null;
    }
    List<String> out = new ArrayList<>();
    list(node).forEach(element -> out.add(text(element)));
    return out;
  }

  /**
   * Reads an array of record links.
   *
   * @param node the node, or {@code null}
   * @return the GUIDs in stored order, a dangling link read as {@code null}; {@code null} when the
   *     value is no array
   */
  @Nullable
  static List<String> links(@Nullable JsonNode node) {
    if (!value(node).isArray()) {
      return null;
    }
    List<String> out = new ArrayList<>();
    list(node).forEach(element -> out.add(link(element)));
    return out;
  }

  /**
   * Whether a node is a sourced cell.
   *
   * @param node the node
   * @return {@code true} for an object with a text {@code state} and a {@code
   *     containsEncryptedSource} field
   */
  private static boolean isCell(@NotNull JsonNode node) {
    return node.isObject() && node.path(STATE).isString() && node.has(ENCRYPTED);
  }
}
