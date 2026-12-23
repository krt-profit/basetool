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

package de.greluc.krt.profit.basetool.backend.starmap.internal;

import java.util.EnumMap;
import java.util.List;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * How many objects of one kind a star system holds.
 *
 * @param kind the kind
 * @param count the number of its objects, those only the list names included
 */
public record StarmapKindCountDto(@NotNull MapObjectKind kind, long count) {

  /**
   * Counts objects by kind.
   *
   * @param objects the objects of a system
   * @return one entry per kind that occurs, in the order of the kinds
   */
  @NotNull
  @Unmodifiable
  static List<StarmapKindCountDto> countsOf(@NotNull List<StarmapObjectDto> objects) {
    return objects.stream()
        .collect(
            Collectors.groupingBy(
                StarmapObjectDto::kind,
                () -> new EnumMap<>(MapObjectKind.class),
                Collectors.counting()))
        .entrySet()
        .stream()
        .map(entry -> new StarmapKindCountDto(entry.getKey(), entry.getValue()))
        .toList();
  }
}
