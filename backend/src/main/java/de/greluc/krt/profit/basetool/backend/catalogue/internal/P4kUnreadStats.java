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

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kRecordCorrections;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import java.util.Arrays;
import org.jetbrains.annotations.NotNull;

/**
 * Tells what a correction does to the base values the import keeps as stored because the catalogue
 * cannot give what they are built from (REQ-P4K-003, REQ-P4K-092).
 */
public final class P4kUnreadStats {

  /** Non-instantiable holder of static helpers. */
  private P4kUnreadStats() {}

  /**
   * Whether the import keeps a stored value a place feeds, although the record holds a value or
   * none there.
   *
   * @param record the record as the catalogue lists it
   * @param place the place, record components joined by {@code .}
   * @return {@code true} when one of the values the place feeds is kept
   */
  public static boolean cover(@NotNull P4kRecord record, @NotNull String place) {
    return record instanceof P4kItemDto item
        && P4kItemStatExtractor.unstated(item.stats()).stream()
            .anyMatch(property -> feeds(place, property));
  }

  /**
   * Whether every base value a corrected place feeds can be computed: each further source of it is
   * readable or one of the record's corrections gives it, whichever was made first.
   *
   * @param corrected the record with all its corrections
   * @param corrections all corrections of the record
   * @param place the corrected place
   * @return {@code false} when a source of such a value stays unknown
   */
  public static boolean settled(
      @NotNull P4kRecord corrected,
      @NotNull P4kRecordCorrections corrections,
      @NotNull String place) {
    P4kItemStats stats = corrected instanceof P4kItemDto item ? item.stats() : null;
    return stats == null
        || Arrays.stream(BlueprintStatProperty.values())
            .filter(property -> feeds(place, property))
            .allMatch(property -> P4kItemStatExtractor.isKnown(property, stats, corrections));
  }

  private static boolean feeds(@NotNull String place, @NotNull BlueprintStatProperty property) {
    return P4kItemStatPlaces.of(property).stream()
        .anyMatch(source -> P4kRecordCorrections.overlap(source, place));
  }
}
