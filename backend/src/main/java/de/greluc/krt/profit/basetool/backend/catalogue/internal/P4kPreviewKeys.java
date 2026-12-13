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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kKeyedRow;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The match keys a preview gives the rows of its run without writing them (REQ-P4K-007): the P4K
 * GUID it stamps and the class name and name it writes, per kind and keyed by row identity.
 */
final class P4kPreviewKeys {

  /** The GUID stamped onto each row. */
  private final Map<P4kKind, Map<P4kKeyedRow, UUID>> guids = new EnumMap<>(P4kKind.class);

  /** The class name and name written onto each row. */
  private final Map<P4kKind, Map<P4kRowKey, Map<P4kKeyedRow, String>>> keys =
      new EnumMap<>(P4kKind.class);

  /**
   * Keeps the GUID the preview stamps onto a row.
   *
   * @param kind the kind
   * @param row the row
   * @param guid the GUID
   */
  void stamp(@NotNull P4kKind kind, @NotNull P4kKeyedRow row, @NotNull UUID guid) {
    guids.computeIfAbsent(kind, _ -> new IdentityHashMap<>()).put(row, guid);
  }

  /**
   * Returns the GUID the preview stamped onto a row.
   *
   * @param kind the kind
   * @param row the row
   * @return the GUID, or {@code null} when the preview stamped none
   */
  @Nullable
  UUID stamped(@NotNull P4kKind kind, @NotNull P4kKeyedRow row) {
    return guids.getOrDefault(kind, Map.of()).get(row);
  }

  /**
   * Keeps a class name or name the preview writes onto a row.
   *
   * @param kind the kind
   * @param row the row
   * @param key the key
   * @param value the value
   */
  void write(
      @NotNull P4kKind kind,
      @NotNull P4kKeyedRow row,
      @NotNull P4kRowKey key,
      @NotNull String value) {
    keys.computeIfAbsent(kind, _ -> new EnumMap<>(P4kRowKey.class))
        .computeIfAbsent(key, _ -> new IdentityHashMap<>())
        .put(row, value);
  }

  /**
   * Returns a class name or name the preview wrote onto a row.
   *
   * @param kind the kind
   * @param row the row
   * @param key the key
   * @return the value, or {@code null} when the preview wrote none
   */
  @Nullable
  String written(@NotNull P4kKind kind, @NotNull P4kKeyedRow row, @NotNull P4kRowKey key) {
    return keys.getOrDefault(kind, Map.of()).getOrDefault(key, Map.of()).get(row);
  }
}
