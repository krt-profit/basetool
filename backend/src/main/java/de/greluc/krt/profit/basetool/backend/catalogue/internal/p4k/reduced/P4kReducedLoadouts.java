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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLoadoutDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLoadoutPortDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kMountFlags;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPortTypeDto;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Reads one row of {@code loadouts} into a loadout of the import's model (REQ-P4K-036).
 *
 * <p>A port's {@code displayNameKey} is kept only as a localisation key of its port definition: a
 * key beginning with {@code @}, not a {@code @LOC…} placeholder, and not taken from an encrypted
 * vehicle implementation, whose {@code display_name} attribute holds raw names as often as keys. A
 * port's origin is the strictest of the cells it stores but its visibility, which keeps an origin
 * of its own (REQ-P4K-085).
 */
final class P4kReducedLoadouts {

  /** The prefix of a localisation key. */
  private static final String KEY_PREFIX = "@";

  /** The prefix of a placeholder key, compared in lower case. */
  private static final String PLACEHOLDER_PREFIX = "@loc";

  /** The field holding nested ports. */
  private static final String PORTS = "ports";

  /** The port's sourced cells the import stores; {@code source} is no sourced cell. */
  private static final List<String> STORED_CELLS =
      List.of(
          "name",
          "minSize",
          "maxSize",
          "types",
          "flags",
          "mountFlags",
          "portTags",
          "requiredTags",
          "displayNameKey",
          "itemGuid");

  /** Non-instantiable holder of static helpers. */
  private P4kReducedLoadouts() {}

  /**
   * Reads one loadout.
   *
   * @param row the {@code loadouts} row
   * @return the loadout
   */
  @NotNull
  static P4kLoadoutDto loadout(@NotNull JsonNode row) {
    return new P4kLoadoutDto(
        P4kReducedCells.guid(row.get("entityGuid")),
        P4kReducedCells.text(row.get("entityKind")),
        P4kReducedCells.texts(row.get("issues")),
        ports(row.get(PORTS)));
  }

  /**
   * Reads sibling ports with their nested ports.
   *
   * @param node the ports array, or {@code null}
   * @return the ports in stored order
   */
  @NotNull
  private static List<P4kLoadoutPortDto> ports(@Nullable JsonNode node) {
    List<P4kLoadoutPortDto> out = new ArrayList<>();
    P4kReducedCells.list(node).forEach(port -> out.add(port(port)));
    return out;
  }

  /**
   * Reads one port.
   *
   * @param port the port object
   * @return the port
   */
  @NotNull
  private static P4kLoadoutPortDto port(@NotNull JsonNode port) {
    return new P4kLoadoutPortDto(
        P4kReducedCells.text(port.get("name")),
        P4kReducedCells.text(port.get("source")),
        P4kReducedCells.integer(port.get("minSize")),
        P4kReducedCells.integer(port.get("maxSize")),
        types(port.get("types")),
        orEmpty(P4kReducedCells.texts(port.get("flags"))),
        mountFlags(port.get("mountFlags")),
        P4kReducedCells.sourcedText(port.get("visibility")),
        orEmpty(P4kReducedCells.texts(port.get("portTags"))),
        orEmpty(P4kReducedCells.texts(port.get("requiredTags"))),
        displayNameKey(port.get("displayNameKey")),
        P4kReducedCells.sourcedGuid(port.get("itemGuid")),
        P4kReducedCells.text(port.get("unresolved")),
        ports(port.get(PORTS)),
        origin(port));
  }

  /**
   * Reads what a port's flags say about mounting an item.
   *
   * @param node the {@code mountFlags} cell, or {@code null}
   * @return the mount flags, or {@code null} when the port states no flags
   */
  @Nullable
  private static P4kMountFlags mountFlags(@Nullable JsonNode node) {
    JsonNode flags = P4kReducedCells.value(node);
    if (!flags.isObject()) {
      return null;
    }
    return new P4kMountFlags(
        P4kReducedCells.text(flags.get("editability")),
        P4kReducedCells.bool(flags.get("swapOnly")),
        P4kReducedCells.list(flags.get("unknownWords")).stream()
            .map(word -> P4kReducedCells.text(word.get("word")))
            .filter(Objects::nonNull)
            .toList());
  }

  /**
   * Returns the origin of a port's own stored values.
   *
   * @param port the port object
   * @return the strictest origin of its stored cells; {@link P4kValueOrigin#ENCRYPTED} when one is
   *     missing
   */
  @NotNull
  private static P4kValueOrigin origin(@NotNull JsonNode port) {
    P4kValueOrigin origin = P4kValueOrigin.UNENCRYPTED;
    for (String cell : STORED_CELLS) {
      origin = origin.and(P4kReducedCells.strictest(port.get(cell)));
    }
    return origin;
  }

  /**
   * Reads the accepted item types of a port with their subtypes.
   *
   * @param node the {@code types} cell, or {@code null}
   * @return the types in stored order, empty when the port states none
   */
  @NotNull
  private static List<P4kPortTypeDto> types(@Nullable JsonNode node) {
    List<P4kPortTypeDto> out = new ArrayList<>();
    for (JsonNode type : P4kReducedCells.list(node)) {
      out.add(
          new P4kPortTypeDto(
              P4kReducedCells.text(type.get("type")),
              orEmpty(P4kReducedCells.texts(type.get("subTypes")))));
    }
    return out;
  }

  /**
   * Turns an absent list into an empty one, as a port lists no flag, tag or subtype.
   *
   * @param values the list, or {@code null}
   * @return the list, or an empty list for {@code null}
   */
  @NotNull
  private static List<String> orEmpty(@Nullable List<String> values) {
    return values == null ? List.of() : values;
  }

  /**
   * Reads the localisation key of a port's definition.
   *
   * @param node the {@code displayNameKey} cell, or {@code null}
   * @return the key, or {@code null} for none, a placeholder and a value of a vehicle
   *     implementation
   */
  @Nullable
  private static String displayNameKey(@Nullable JsonNode node) {
    String key = P4kReducedCells.text(node);
    if (key == null || P4kReducedCells.encrypted(node) || !key.startsWith(KEY_PREFIX)) {
      return null;
    }
    return key.toLowerCase(Locale.ROOT).startsWith(PLACEHOLDER_PREFIX) ? null : key;
  }
}
