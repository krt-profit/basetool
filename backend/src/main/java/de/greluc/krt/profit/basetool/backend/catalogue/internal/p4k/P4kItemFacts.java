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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The item facts of one catalogue item (REQ-P4K-110), each with the origin of the rows it is read
 * from (REQ-P4K-085).
 *
 * @param values the finite values by fact, in the fact's {@link GameItemFact#getUnit() unit}
 * @param origins the origin of each value's rows
 * @param unstated the facts the item has whose values the catalogue states in a form the import
 *     does not read, so a stored value stays
 */
public record P4kItemFacts(
    @NotNull @Unmodifiable Map<GameItemFact, Double> values,
    @NotNull @Unmodifiable Map<GameItemFact, P4kValueOrigin> origins,
    @NotNull @Unmodifiable Set<GameItemFact> unstated) {

  /**
   * Copies the maps and the set so the facts cannot change afterwards.
   *
   * @param values the finite values by fact
   * @param origins the origin of each value's rows
   * @param unstated the facts whose values the import does not read
   */
  public P4kItemFacts {
    values = Map.copyOf(values);
    origins = Map.copyOf(origins);
    unstated = Set.copyOf(unstated);
  }

  /**
   * Returns the origin of one fact's value.
   *
   * @param fact the fact
   * @return the origin of its rows; {@link P4kValueOrigin#ENCRYPTED} when none is known
   */
  @NotNull
  public P4kValueOrigin originOf(@NotNull GameItemFact fact) {
    return origins.getOrDefault(fact, P4kValueOrigin.ENCRYPTED);
  }
}
