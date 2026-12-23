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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kRecordCorrections;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import java.util.Collection;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;

/**
 * Tells which values of a record the import keeps as stored because the catalogue cannot give what
 * they are built from (REQ-P4K-003), although the record holds a value or none there.
 */
public final class P4kUnreadPlaces {

  /** Non-instantiable holder of static helpers. */
  private P4kUnreadPlaces() {}

  /**
   * Whether a place holds such a value.
   *
   * @param record the record as the catalogue lists it
   * @param place the place, record components joined by {@code .}
   * @return {@code true} when a kept value lies at the place, in it or around it
   */
  public static boolean cover(@NotNull P4kRecord record, @NotNull String place) {
    return record instanceof P4kItemDto item
        && of(item).anyMatch(unread -> P4kRecordCorrections.overlap(unread, place));
  }

  @NotNull
  private static Stream<String> of(@NotNull P4kItemDto item) {
    Stream.Builder<String> lists = Stream.builder();
    if (P4kItemStatExtractor.fireModesUnstated(item.stats())) {
      lists.add(P4kItemStatPlaces.FIRE_MODES);
    }
    if (item.defaultMounts() != null && item.defaultMounts().unreadable()) {
      lists.add(P4kDefaultMountReconciler.VEHICLES);
    }
    if (item.ports() != null && !item.ports().isKnown()) {
      lists.add(P4kItemPortReconciler.PORTS);
    }
    return Stream.concat(
        P4kItemStatExtractor.unstated(item.stats()).stream()
            .map(P4kItemStatPlaces::of)
            .flatMap(Collection::stream),
        lists.build());
  }
}
