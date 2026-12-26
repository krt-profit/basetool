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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFactUnit;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItemValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ValueAssumption;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One stored value of a part (REQ-LCALC-003).
 *
 * @param fact what the value is
 * @param unit its unit
 * @param value the value
 * @param assumption the assumption it rests on, or {@code null} when it is evidenced
 *     (REQ-LCALC-001)
 */
public record LoadoutFactDto(
    @NotNull GameItemFact fact,
    @NotNull GameItemFactUnit unit,
    double value,
    @Nullable ValueAssumption assumption) {

  /**
   * Lists some of a part's stored values.
   *
   * @param values the part's values
   * @param shown the facts to list
   * @return the stated ones in the order of the facts
   */
  static @NotNull @Unmodifiable List<LoadoutFactDto> of(
      @NotNull LoadoutItemValues values, @NotNull Set<GameItemFact> shown) {
    return values.facts().entrySet().stream()
        .filter(stated -> shown.contains(stated.getKey()))
        .sorted(Map.Entry.comparingByKey())
        .map(stated ->
            new LoadoutFactDto(
                stated.getKey(),
                stated.getKey().getUnit(),
                stated.getValue(),
                stated.getKey().getAssumption()))
        .toList();
  }
}
