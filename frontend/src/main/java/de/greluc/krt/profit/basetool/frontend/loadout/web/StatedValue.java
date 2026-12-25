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

package de.greluc.krt.profit.basetool.frontend.loadout.web;

import de.greluc.krt.profit.basetool.frontend.loadout.model.Channels;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutSumDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutValueKind;
import de.greluc.krt.profit.basetool.frontend.loadout.model.SlotPartDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ValueAssumption;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One value of the calculator as numbers, before it is written.
 *
 * @param label its part of the message key {@code loadout.value.<label>}
 * @param kind what a report of a wrong value names it, or {@code null}
 * @param amounts the amount per unit, {@link #PLAIN} for a number without one, or {@code null} when
 *     the value is unknown
 * @param channels the damage per type, empty for a value that is no damage
 * @param missing the parts that state no value
 * @param assumptions what it rests on
 */
record StatedValue(
    @NotNull String label,
    @Nullable LoadoutValueKind kind,
    @Nullable @Unmodifiable Map<String, Double> amounts,
    @NotNull @Unmodifiable Map<String, Double> channels,
    @NotNull @Unmodifiable List<SlotPartDto> missing,
    @NotNull @Unmodifiable List<ValueAssumption> assumptions) {

  /** The unit of a number without one. */
  static final String PLAIN = "NONE";

  /**
   * Reads a sum of damage.
   *
   * @param label its part of the message key
   * @param kind what a report names it, or {@code null}
   * @param sum the sum
   * @return the value
   */
  static @NotNull StatedValue damage(
      @NotNull String label,
      @Nullable LoadoutValueKind kind,
      @NotNull LoadoutSumDto<Channels> sum) {
    Channels damage = sum.value();
    return new StatedValue(
        label,
        kind,
        damage == null ? null : Map.of(PLAIN, damage.total()),
        damage == null ? Map.of() : damage.channels(),
        sum.missing(),
        sum.assumptions());
  }

  /**
   * Reads a sum in one or several units.
   *
   * @param label its part of the message key
   * @param kind what a report names it, or {@code null}
   * @param sum the sum
   * @param amounts returns the amount per unit
   * @param <V> what the sum holds
   * @return the value
   */
  static <V> @NotNull StatedValue sum(
      @NotNull String label,
      @Nullable LoadoutValueKind kind,
      @NotNull LoadoutSumDto<V> sum,
      @NotNull Function<V, Map<String, Double>> amounts) {
    return new StatedValue(
        label,
        kind,
        sum.value() == null
            ? null
            : Collections.unmodifiableMap(new TreeMap<>(amounts.apply(sum.value()))),
        Map.of(),
        sum.missing(),
        sum.assumptions());
  }

  /**
   * Reads a stored value of one part.
   *
   * @param label its part of the message key
   * @param kind what a report names it, or {@code null}
   * @param amount the value, or {@code null} when it is unknown
   * @param unit its unit
   * @return the value
   */
  static @NotNull StatedValue stored(
      @NotNull String label,
      @Nullable LoadoutValueKind kind,
      @Nullable Double amount,
      @NotNull String unit) {
    return new StatedValue(
        label, kind, amount == null ? null : Map.of(unit, amount), Map.of(), List.of(), List.of());
  }

  /**
   * Tells whether the value can stand in a comparison.
   *
   * @return {@code false} while it is unknown or incomplete
   */
  boolean complete() {
    return amounts != null && missing.isEmpty();
  }
}
