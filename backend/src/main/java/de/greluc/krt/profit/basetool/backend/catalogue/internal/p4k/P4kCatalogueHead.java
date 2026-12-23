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

import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The head of a catalogue: its format, {@code source}, the completeness per kind and whether the
 * export read everything it needed.
 *
 * @param format the format the file is in, or {@code null} when it is none the import reads
 * @param source the source block, or {@code null} when the file has none
 * @param completeness the completeness per catalogue field name of the model ({@link
 *     P4kKind#getCatalogueField()}, {@link P4kCatalogue#PAINTS}, …); empty when the file states
 *     none
 * @param exportComplete whether the export states that it read every entry it asked for
 */
public record P4kCatalogueHead(
    @Nullable P4kCatalogueFormat format,
    @Nullable P4kSource source,
    @NotNull @Unmodifiable Map<String, P4kKindCompleteness> completeness,
    boolean exportComplete) {

  /**
   * Copies the completeness map without its {@code null} entries.
   *
   * @param format the format the file is in
   * @param source the source block
   * @param completeness the completeness per catalogue field name
   * @param exportComplete whether the export read every entry it asked for
   */
  public P4kCatalogueHead {
    completeness =
        completeness.entrySet().stream()
            .filter(e -> e.getKey() != null && e.getValue() != null)
            .collect(Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
  }

  /**
   * Returns this head with the completeness of one more kind, which the file states in its own
   * dataset rather than in its completeness rows.
   *
   * @param kind the kind
   * @param complete whether the kind is complete
   * @return the head with the kind's entry set
   */
  @NotNull
  public P4kCatalogueHead withCompleteness(@NotNull P4kKind kind, boolean complete) {
    Map<String, P4kKindCompleteness> entries = new HashMap<>(completeness);
    entries.put(
        kind.getCatalogueField(),
        new P4kKindCompleteness(
            complete ? P4kKindCompleteness.COMPLETE : P4kKindCompleteness.PARTIAL, null));
    return new P4kCatalogueHead(format, source, entries, exportComplete);
  }

  /**
   * Whether a kind is complete; a kind without an entry reads as partial.
   *
   * @param kind the kind
   * @return {@code true} when the catalogue states the kind complete
   */
  public boolean isComplete(@NotNull P4kKind kind) {
    return isComplete(kind.getCatalogueField());
  }

  /**
   * Whether the kind a top-level field holds is complete; a field without an entry reads as
   * partial.
   *
   * @param catalogueField the field, e.g. {@code paints}
   * @return {@code true} when the catalogue states the kind complete
   */
  public boolean isComplete(@NotNull String catalogueField) {
    P4kKindCompleteness entry = completeness.get(catalogueField);
    return entry != null && entry.isComplete();
  }

  /**
   * Whether the export lists no row of a dataset a field is built from.
   *
   * @param catalogueField the field, e.g. {@code fuelTanks}
   * @return {@code true} when the field is incomplete because a dataset of it is empty
   */
  public boolean isEmpty(@NotNull String catalogueField) {
    P4kKindCompleteness entry = completeness.get(catalogueField);
    return entry != null && entry.isEmpty();
  }

  /**
   * Returns the Build of the source, if both are present.
   *
   * @return the Build, or {@code null}
   */
  @Nullable
  public P4kBuild build() {
    return source == null ? null : source.build();
  }
}
