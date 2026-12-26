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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The item types a loadout port takes (REQ-P4K-103). Types and subtypes compare ignoring case. An
 * entry without a subtype takes every subtype of its type, and an item without a subtype fits every
 * entry of its type.
 *
 * @param entries the port's entries, each {@code Type} or {@code Type.SubType}
 */
public record AcceptedItemTypes(@NotNull @Unmodifiable List<String> entries) {

  /** The subtype the game files give an item that names none. */
  private static final String UNDEFINED_SUBTYPE = "UNDEFINED";

  /** What joins a type and its subtype in an entry. */
  private static final char SUBTYPE_SEPARATOR = '.';

  /** Copies the entries. */
  public AcceptedItemTypes {
    entries = List.copyOf(entries);
  }

  /**
   * Returns the types without their subtypes.
   *
   * @return the types in lower case, empty when the port takes none
   */
  @NotNull
  @Unmodifiable
  public Set<String> names() {
    return entries.stream()
        .map(AcceptedItemTypes::typeOf)
        .map(type -> type.toLowerCase(Locale.ROOT))
        .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * Whether the port takes items of a type.
   *
   * @param type the item's type
   * @param subType the item's subtype, or {@code null}
   * @return {@code true} when an entry matches both
   */
  public boolean take(@NotNull String type, @Nullable String subType) {
    return entries.stream()
        .anyMatch(entry ->
            typeOf(entry).equalsIgnoreCase(type) && subTypeMatches(subTypeOf(entry), subType));
  }

  @NotNull
  private static String typeOf(@NotNull String entry) {
    int separator = entry.indexOf(SUBTYPE_SEPARATOR);
    return separator < 0 ? entry : entry.substring(0, separator);
  }

  @Nullable
  private static String subTypeOf(@NotNull String entry) {
    int separator = entry.indexOf(SUBTYPE_SEPARATOR);
    return separator < 0 ? null : entry.substring(separator + 1);
  }

  private static boolean subTypeMatches(
      @Nullable String entrySubType, @Nullable String itemSubType) {
    return namesNoSubType(entrySubType)
        || namesNoSubType(itemSubType)
        || entrySubType.equalsIgnoreCase(itemSubType);
  }

  @Contract("null -> true")
  private static boolean namesNoSubType(@Nullable String subType) {
    return subType == null || subType.isBlank() || UNDEFINED_SUBTYPE.equalsIgnoreCase(subType);
  }
}
