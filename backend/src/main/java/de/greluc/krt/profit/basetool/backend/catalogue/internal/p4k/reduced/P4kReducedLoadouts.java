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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Reads one row of {@code loadouts} into a loadout of the import's model (REQ-P4K-036).
 *
 * <p>A port's {@code displayNameKey} is kept only as a localisation key of its port definition: a
 * key beginning with {@code @}, not a {@code @LOC…} placeholder, and not taken from an encrypted
 * vehicle implementation, whose {@code display_name} attribute holds raw names as often as keys.
 * Any other text of an open source cannot be used. A port's origin is the strictest of the cells it
 * stores but its visibility, which keeps an origin of its own (REQ-P4K-085).
 */
final class P4kReducedLoadouts {

  /** The prefix of a localisation key. */
  private static final String KEY_PREFIX = "@";

  /** The prefix of a placeholder key, compared in lower case. */
  private static final String PLACEHOLDER_PREFIX = "@loc";

  /** The field holding nested ports. */
  private static final String PORTS = "ports";

  /** What leads to a field of a port at any depth. */
  private static final Pattern NESTING = Pattern.compile("^(ports\\.)+");

  /** The field holding what a port's flags say about mounting an item; a port may lack it. */
  private static final String MOUNT_FLAGS = "mountFlags";

  /** The field holding a port's visibility; a port may lack it. */
  private static final String VISIBILITY = "visibility";

  /** What stands for an issue code that cannot be read. */
  private static final String UNREADABLE_ISSUE = "unreadable";

  /** The field holding the localisation key of the port's display name. */
  private static final String DISPLAY_NAME_KEY = "displayNameKey";

  /** The port's sourced cells the import stores; {@code source} is no sourced cell. */
  private static final List<String> STORED_CELLS =
      List.of(
          "name",
          "minSize",
          "maxSize",
          "types",
          "flags",
          MOUNT_FLAGS,
          "portTags",
          "requiredTags",
          DISPLAY_NAME_KEY,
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
    P4kReducedEntry loadout = P4kReducedEntry.of(row);
    List<P4kLoadoutPortDto> ports = loadout.list(PORTS, P4kReducedLoadouts::port);
    return new P4kLoadoutDto(
        P4kReducedCells.guid(row.get("entityGuid")),
        P4kReducedCells.text(row.get("entityKind")),
        issues(row.get("issues")),
        ports,
        loadout.unusable().stream()
            .map(path -> NESTING.matcher(path).replaceFirst(PORTS + "."))
            .distinct()
            .sorted()
            .toList());
  }

  /**
   * Reads the codes of what kept part of the loadout from being read.
   *
   * @param node the list, or {@code null}
   * @return the codes, {@value #UNREADABLE_ISSUE} for each one and for a list that cannot be read
   */
  @NotNull
  private static List<String> issues(@Nullable JsonNode node) {
    return P4kReducedCells.isNoList(node)
        ? List.of(UNREADABLE_ISSUE)
        : P4kReducedCells.elements(node).stream()
            .map(code -> Objects.requireNonNullElse(P4kReducedCells.text(code), UNREADABLE_ISSUE))
            .toList();
  }

  /**
   * Reads one port with its nested ports.
   *
   * @param port the port
   * @return the port
   */
  @NotNull
  private static P4kLoadoutPortDto port(@NotNull P4kReducedEntry port) {
    return new P4kLoadoutPortDto(
        port.text("name"),
        port.text("source"),
        port.integer("minSize"),
        port.integer("maxSize"),
        port.list("types", type -> new P4kPortTypeDto(type.text("type"), type.texts("subTypes"))),
        port.texts("flags"),
        port.lacks(MOUNT_FLAGS) ? null : mountFlags(port.in(MOUNT_FLAGS)),
        port.lacks(VISIBILITY)
            ? P4kSourced.absent()
            : port.sourced(VISIBILITY, P4kReducedCells::sourcedText),
        port.texts("portTags"),
        port.texts("requiredTags"),
        port.sourced(DISPLAY_NAME_KEY, P4kReducedLoadouts::displayNameKey).value(),
        port.sourced("itemGuid", P4kReducedCells::sourcedGuid),
        port.text("unresolved"),
        port.list(PORTS, P4kReducedLoadouts::port),
        origin(port.cell()));
  }

  /**
   * Reads what a port's flags say about mounting an item.
   *
   * @param flags the {@code mountFlags}
   * @return the mount flags, or {@code null} when the port states no flags
   */
  @Nullable
  private static P4kMountFlags mountFlags(@NotNull P4kReducedEntry flags) {
    return flags.isObject()
        ? new P4kMountFlags(
            flags.text("editability"),
            flags.bool("swapOnly"),
            flags.list("unknownWords", word -> word.text("word")).stream()
                .filter(Objects::nonNull)
                .toList())
        : null;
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
      origin = origin.and(P4kReducedCells.strictest(P4kReducedCells.child(port, cell)));
    }
    return origin;
  }

  /**
   * Reads the localisation key of a port's definition.
   *
   * @param cell the cell of the key
   * @return the key; none for a placeholder and for a text of an encrypted source, {@link
   *     P4kGap#UNREADABLE} for any other text that is no key
   */
  @NotNull
  private static P4kSourced<String> displayNameKey(@Nullable JsonNode cell) {
    P4kSourced<String> text = P4kReducedCells.sourcedText(cell);
    return P4kReducedCells.encrypted(cell)
        ? text.resolve(_ -> null)
        : text.<String>map(key -> key.startsWith(KEY_PREFIX) ? key : null)
            .resolve(key -> isPlaceholder(key) ? null : key);
  }

  private static boolean isPlaceholder(@NotNull String key) {
    return key.toLowerCase(Locale.ROOT).startsWith(PLACEHOLDER_PREFIX);
  }
}
