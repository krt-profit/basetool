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

import java.util.Arrays;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * How many objects of one kind a star system holds.
 *
 * @param kind the kind
 * @param count the number of its objects, those only the list names included
 * @param shownAtFirst how many of them show before the member switches a kind (REQ-MAP-010)
 */
public record StarmapKindCountDto(@NotNull MapObjectKind kind, long count, long shownAtFirst) {

  /**
   * Counts objects by kind.
   *
   * @param objects the objects of a system
   * @return one entry per kind that occurs, in the order of the kinds
   */
  @NotNull
  @Unmodifiable
  static List<StarmapKindCountDto> countsOf(@NotNull List<StarmapObjectDto> objects) {
    return Arrays.stream(MapObjectKind.values())
        .map(kind -> countOf(kind, objects))
        .filter(count -> count.count() > 0)
        .toList();
  }

  @NotNull
  private static StarmapKindCountDto countOf(
      @NotNull MapObjectKind kind, @NotNull List<StarmapObjectDto> objects) {
    List<StarmapObjectDto> ofKind =
        objects.stream().filter(object -> object.kind() == kind).toList();
    return new StarmapKindCountDto(
        kind, ofKind.size(), ofKind.stream().filter(StarmapObjectDto::shownAtFirst).count());
  }
}
