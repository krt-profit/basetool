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

package de.greluc.krt.profit.basetool.frontend.starmap.web;

import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapObjectDto;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapResponse;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The objects a starmap shows and where its terminals stand.
 *
 * @param source the starmap they were read from, or {@code null} for none; a newer one is another
 *     instance
 * @param objects the map objects
 * @param objectOfTerminal the map object of each terminal
 */
record StarmapObjectIds(
    @Nullable StarmapResponse source,
    @NotNull @Unmodifiable Set<UUID> objects,
    @NotNull @Unmodifiable Map<UUID, UUID> objectOfTerminal) {

  /** No starmap at all. */
  static final StarmapObjectIds NONE = new StarmapObjectIds(null, Set.of(), Map.of());

  /**
   * Collects the ids of a starmap, unless they are at hand.
   *
   * @param starmap the starmap
   * @param known the ids at hand
   * @return the ids of this starmap
   */
  static @NotNull StarmapObjectIds of(
      @NotNull StarmapResponse starmap, @NotNull StarmapObjectIds known) {
    if (known.source == starmap) {
      return known;
    }
    List<StarmapObjectDto> objects =
        starmap.systems().stream().flatMap(system -> system.objects().stream()).toList();
    return new StarmapObjectIds(
        starmap,
        objects.stream().map(StarmapObjectDto::id).collect(Collectors.toUnmodifiableSet()),
        objects.stream()
            .flatMap(object ->
                object.terminals().stream().map(terminal -> Map.entry(terminal.id(), object.id())))
            .collect(
                Collectors.toUnmodifiableMap(
                    Map.Entry::getKey, Map.Entry::getValue, (first, _) -> first)));
  }
}
