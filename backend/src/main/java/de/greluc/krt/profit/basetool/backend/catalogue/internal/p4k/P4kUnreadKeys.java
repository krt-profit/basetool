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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/** Counts the rows whose key cannot be read per dataset and key field (REQ-P4K-003). */
public final class P4kUnreadKeys {

  /** The rows by dataset and field, in the order of the first one. */
  private final Map<Place, Integer> rows = new LinkedHashMap<>();

  /**
   * The place of a key.
   *
   * @param kind the kind the dataset belongs to
   * @param dataset the dataset path
   * @param field the key field
   */
  private record Place(@NotNull P4kKind kind, @NotNull String dataset, @NotNull String field) {}

  /**
   * Counts one row.
   *
   * @param kind the kind the dataset belongs to
   * @param dataset the dataset path
   * @param field the key field that cannot be read
   */
  public void add(@NotNull P4kKind kind, @NotNull String dataset, @NotNull String field) {
    rows.merge(new Place(kind, dataset, field), 1, Integer::sum);
  }

  /**
   * Whether every row could be read.
   *
   * @return {@code true} when no row was counted
   */
  public boolean isEmpty() {
    return rows.isEmpty();
  }

  /**
   * Names the datasets with such a row.
   *
   * @return the dataset paths
   */
  @NotNull
  @Unmodifiable
  public Set<String> datasets() {
    return rows.keySet().stream().map(Place::dataset).collect(Collectors.toUnmodifiableSet());
  }

  /**
   * Lists the counts.
   *
   * @return one entry per dataset and key field
   */
  @NotNull
  @Unmodifiable
  public List<P4kUnreadKey> counted() {
    return rows.entrySet().stream()
        .map(entry ->
            new P4kUnreadKey(
                entry.getKey().kind(),
                entry.getKey().dataset(),
                entry.getKey().field(),
                entry.getValue()))
        .toList();
  }
}
