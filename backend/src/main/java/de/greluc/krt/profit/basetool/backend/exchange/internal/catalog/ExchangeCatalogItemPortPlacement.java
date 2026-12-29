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

package de.greluc.krt.profit.basetool.backend.exchange.internal.catalog;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueItemPortFacts;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Places a correction of one of an item's declared ports in a row's {@code ports} (REQ-CATX-015).
 * The internal placement path identifies the stored port by its container and ordinal together, by
 * position or by a unique component value.
 *
 * @param declared every stored port, ordered by container and ordinal
 * @param delivered the ports the variant delivers, in row order
 * @param flags whether the variant delivers the ports' flags
 */
record ExchangeCatalogItemPortPlacement(
    @NotNull @Unmodifiable List<CatalogueItemPortFacts> declared,
    @NotNull @Unmodifiable List<CatalogueItemPortFacts> delivered,
    boolean flags) {

  /**
   * A field of one declared port: group 1 a position, or groups 2 and 3 a component and its value;
   * group 4 the field.
   */
  private static final Pattern PORT =
      Pattern.compile(
          "ports\\.ports\\[(?:(\\d{1,9})|(port|container|ordinal|name)=([^\\]]+))]\\.([A-Za-z]+)");

  /** The port fields a correction replaces as a whole, each delivered under the same name. */
  private static final Set<String> VALUES =
      Set.of("container", "ordinal", "name", "minSize", "maxSize");

  /** The port fields a correction replaces one entry at a time. */
  private static final Set<String> LISTS = Set.of("flags", "portTags", "requiredTags");

  /** The field only the member variant delivers. */
  private static final String FLAGS = "flags";

  /**
   * Finds the row field that carries a port correction's value.
   *
   * @param correction the correction
   * @return {@code /ports/<i>/<field>}, or {@code null} when the path names no placed port field or
   *     the variant does not deliver it
   */
  @Nullable
  String pointer(@NotNull CatalogueCorrection correction) {
    Matcher matcher = PORT.matcher(correction.placementPath());
    if (!matcher.matches()) {
      return null;
    }
    String field = matcher.group(4);
    boolean entry = correction.index() != null;
    boolean placed = entry ? LISTS.contains(field) : VALUES.contains(field);
    if (!placed || (FLAGS.equals(field) && !flags)) {
      return null;
    }
    CatalogueItemPortFacts port =
        matcher.group(1) != null
            ? at(Integer.parseInt(matcher.group(1)))
            : matching(matcher.group(2), matcher.group(3));
    int position = port == null ? -1 : delivered.indexOf(port);
    return position < 0 ? null : "/ports/" + position + "/" + field;
  }

  /**
   * Reads the port at a position in the stored list.
   *
   * @param position the position
   * @return the port, or {@code null} beyond the list
   */
  @Nullable
  private CatalogueItemPortFacts at(int position) {
    return position < declared.size() ? declared.get(position) : null;
  }

  /**
   * Finds the one port whose component holds a value, compared as text.
   *
   * @param component the composite {@code port} key, {@code container}, {@code ordinal} or {@code
   *     name}
   * @param value the value
   * @return the port, or {@code null} when none or several match
   */
  @Nullable
  private CatalogueItemPortFacts matching(@NotNull String component, @NotNull String value) {
    Function<CatalogueItemPortFacts, String> text =
        switch (component) {
          case "port" -> port -> CatalogueCorrection.portKey(port.container(), port.ordinal());
          case "container" -> port -> Integer.toString(port.container());
          case "ordinal" -> port -> Integer.toString(port.ordinal());
          default -> CatalogueItemPortFacts::name;
        };
    List<CatalogueItemPortFacts> matches =
        declared.stream().filter(port -> value.equals(text.apply(port))).toList();
    return matches.size() == 1 ? matches.getFirst() : null;
  }
}
