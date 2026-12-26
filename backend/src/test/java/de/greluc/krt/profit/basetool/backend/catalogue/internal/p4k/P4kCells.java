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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import org.jetbrains.annotations.NotNull;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Writes the sourced cells and rows of a reduced catalogue as JSON text, for the import's tests.
 */
public final class P4kCells {

  /** A cell whose source leaves the value out. */
  public static final String ABSENT =
      "{\"state\":\"absent\",\"value\":null,\"containsEncryptedSource\":false}";

  /** A cell the catalogue could not read. */
  public static final String UNREADABLE =
      "{\"state\":\"unreadable\",\"value\":null,\"containsEncryptedSource\":null}";

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  private static final String UNREADABLE_STATE = "unreadable";
  private static final String ENCRYPTED_MARKER = "containsEncryptedSource";

  /** Non-instantiable holder of static helpers. */
  private P4kCells() {}

  /**
   * Builds a cell without a value; an unreadable one has no marker, as in the export.
   *
   * @param state the cell's state, e.g. {@code unreadable}
   * @return the cell
   */
  @NotNull
  public static ObjectNode withState(@NotNull String state) {
    ObjectNode cell = MAPPER.createObjectNode().put("state", state).putNull("value");
    return UNREADABLE_STATE.equals(state)
        ? cell.putNull(ENCRYPTED_MARKER)
        : cell.put(ENCRYPTED_MARKER, false);
  }

  /**
   * Wraps a value in a present cell with an unencrypted source.
   *
   * @param value the value's JSON
   * @return the cell's JSON
   */
  @NotNull
  public static String cell(@NotNull String value) {
    return "{\"state\":\"present\",\"value\":" + value + ",\"containsEncryptedSource\":false}";
  }

  /**
   * Wraps a value in a present cell with an encrypted source.
   *
   * @param value the value's JSON
   * @return the cell's JSON
   */
  @NotNull
  public static String encrypted(@NotNull String value) {
    return "{\"state\":\"present\",\"value\":" + value + ",\"containsEncryptedSource\":true}";
  }

  /**
   * Writes the cell of a text.
   *
   * @param text the text
   * @return the cell's JSON
   */
  @NotNull
  public static String text(@NotNull String text) {
    return cell('"' + text + '"');
  }

  /**
   * Writes the cell of a 32-bit float.
   *
   * @param value the number
   * @return the cell's JSON
   */
  @NotNull
  public static String number(double value) {
    return cell("{\"type\":\"f32\",\"finite\":" + value + "}");
  }

  /**
   * Writes the row of an owner's component.
   *
   * @param owner the owner's GUID
   * @param ordinal the component's ordinal
   * @param fields the row's further fields, each a name followed by its JSON
   * @return the row
   */
  @NotNull
  public static ObjectNode component(
      @NotNull String owner, int ordinal, @NotNull String... fields) {
    return (ObjectNode)
        MAPPER.readTree(
            object(
                concat(
                    new String[] {
                      "ownerGuid", text(owner), "componentOrdinal", cell(String.valueOf(ordinal))
                    },
                    fields)));
  }

  /**
   * Writes an object.
   *
   * @param fields the fields, each a name followed by its JSON
   * @return the object's JSON
   * @throws IllegalArgumentException when the last name has no JSON
   */
  @NotNull
  public static String object(@NotNull String... fields) {
    if (fields.length % 2 != 0) {
      throw new IllegalArgumentException(
          "The field " + fields[fields.length - 1] + " has no JSON value.");
    }
    StringBuilder json = new StringBuilder("{");
    for (int index = 0; index < fields.length; index += 2) {
      json.append(index == 0 ? "\"" : ",\"")
          .append(fields[index])
          .append("\":")
          .append(fields[index + 1]);
    }
    return json.append('}').toString();
  }

  private static String[] concat(String[] first, String[] second) {
    String[] all = new String[first.length + second.length];
    System.arraycopy(first, 0, all, 0, first.length);
    System.arraycopy(second, 0, all, first.length, second.length);
    return all;
  }
}
