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

package de.greluc.krt.profit.basetool.frontend.loadout.model;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What the slot table shows beside the slots when nobody edits it (REQ-LOADOUT-035).
 *
 * @param values the values of the parts by slot path
 * @param qualities the crafting qualities of the parts by slot path
 * @param deviating the paths of the slots with another part than the factory one and of the slots
 *     above them
 */
public record LoadoutReading(
    @NotNull @Unmodifiable Map<String, List<PartValueLine>> values,
    @NotNull @Unmodifiable Map<String, List<SlotQualityDto>> qualities,
    @NotNull @Unmodifiable Set<String> deviating) {

  /**
   * Copies the collections.
   *
   * @param values the values of the parts
   * @param qualities the crafting qualities of the parts
   * @param deviating the paths of the deviating slots and of those above them
   */
  public LoadoutReading {
    values = Map.copyOf(values);
    qualities = Map.copyOf(qualities);
    deviating = Set.copyOf(deviating);
  }

  /**
   * Lists the values of the part in a slot.
   *
   * @param row the slot
   * @return its values, none for an empty slot
   */
  public @NotNull @Unmodifiable List<PartValueLine> valuesOf(@NotNull LoadoutRow row) {
    return values.getOrDefault(row.slot().path(), List.of());
  }

  /**
   * Lists the qualities the owner stated for the part in a slot.
   *
   * @param row the slot
   * @return the recipe positions with a quality
   */
  public @NotNull @Unmodifiable List<SlotQualityDto> qualitiesOf(@NotNull LoadoutRow row) {
    return qualities.getOrDefault(row.slot().path(), List.of());
  }

  /**
   * Lists what the values of the part in a slot rest on.
   *
   * @param row the slot
   * @return each assumption once
   */
  public @NotNull @Unmodifiable List<ValueAssumption> assumptionsOf(@NotNull LoadoutRow row) {
    return valuesOf(row).stream()
        .map(PartValueLine::assumption)
        .filter(Objects::nonNull)
        .distinct()
        .toList();
  }

  /**
   * Tells whether a slot has more to show than its row.
   *
   * @param row the slot
   * @return {@code true} for a slot that opens
   */
  public boolean opens(@NotNull LoadoutRow row) {
    return row.stale() || !valuesOf(row).isEmpty() || !qualitiesOf(row).isEmpty();
  }

  /**
   * Tells whether a row stays while only deviations are listed.
   *
   * @param row the slot, or a run of equal ones
   * @return {@code true} when one of its slots deviates or stands above one that does
   */
  public boolean deviates(@NotNull LoadoutRow row) {
    return Stream.concat(Stream.of(row), row.members().stream())
        .anyMatch(slot -> deviating.contains(slot.slot().path()));
  }

  /**
   * Tells whether a group stays while only deviations are listed.
   *
   * @param band the group
   * @return {@code true} when one of its rows stays
   */
  public boolean groupDeviates(@NotNull LoadoutBand band) {
    return band.rows().stream().anyMatch(this::deviates);
  }
}
