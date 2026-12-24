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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ValueAssumption;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotPartDto;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.BinaryOperator;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * An installed sum of p4kx formula version 2: contributions add up in placement order, and one
 * without a value leaves the sum of the others and is named, never counted as zero (REQ-LCALC-004).
 *
 * @param <V> what is added up
 */
@RequiredArgsConstructor
final class InstalledSum<V> {

  /** Adds a contribution to the sum so far. */
  private final BinaryOperator<V> plus;

  private final Set<ValueAssumption> assumptions = EnumSet.noneOf(ValueAssumption.class);
  private final List<SlotPartDto> missing = new ArrayList<>();
  private @Nullable V known;

  /**
   * Adds the contribution of one mounted part.
   *
   * @param part the part with its slot
   * @param value its value, or {@code null} when it states none
   * @param restsOn the assumptions behind the value
   */
  void add(
      @NotNull SlotPartDto part, @Nullable V value, @NotNull Collection<ValueAssumption> restsOn) {
    if (value == null) {
      missing.add(part);
      return;
    }
    V before = known;
    known = before == null ? value : plus.apply(before, value);
    assumptions.addAll(restsOn);
  }

  /**
   * Notes an assumption behind a part that adds nothing to the sum.
   *
   * @param assumption the assumption
   */
  void assume(@NotNull ValueAssumption assumption) {
    assumptions.add(assumption);
  }

  /**
   * Returns the sum.
   *
   * @return the sum with what it lacks and assumes, without a value when no part states one, or
   *     {@code null} when nothing contributes and nothing is assumed
   */
  @Nullable
  LoadoutSumDto<V> total() {
    if (known == null && missing.isEmpty() && assumptions.isEmpty()) {
      return null;
    }
    return new LoadoutSumDto<>(state(), known, List.copyOf(assumptions), missing);
  }

  private @NotNull SumState state() {
    if (missing.isEmpty()) {
      return SumState.COMPLETE;
    }
    return known == null ? SumState.UNAVAILABLE : SumState.PARTIAL;
  }
}
