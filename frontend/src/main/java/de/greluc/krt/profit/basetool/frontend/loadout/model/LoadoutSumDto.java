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

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What the mounted parts of a loadout add up to (REQ-LCALC-004).
 *
 * @param state how much of the sum is known
 * @param value the sum of the parts that state a value, or {@code null} when none does; without one
 *     a complete sum says that nothing contributes, as far as its assumptions hold
 * @param assumptions the assumptions the sum rests on, empty when it is evidenced (REQ-LCALC-001)
 * @param missing the parts that contribute and state no value, in game order of their slots
 * @param <V> the value's type
 */
@DtoMirror
public record LoadoutSumDto<V>(
    @NotNull SumState state,
    @Nullable V value,
    @NotNull @Unmodifiable List<ValueAssumption> assumptions,
    @NotNull @Unmodifiable List<SlotPartDto> missing) {

  /**
   * Copies the lists.
   *
   * @param state how much of the sum is known
   * @param value the sum of the parts that state a value
   * @param assumptions the assumptions the sum rests on
   * @param missing the parts that contribute and state no value
   */
  public LoadoutSumDto {
    assumptions = List.copyOf(assumptions);
    missing = List.copyOf(missing);
  }
}
