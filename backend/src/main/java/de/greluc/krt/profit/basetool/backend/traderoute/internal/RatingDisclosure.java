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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingAggregate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Leaves an aggregate in an answer only while enough members report on its object, also in a route
 * stored earlier (REQ-TRADE-125).
 */
@Component
@RequiredArgsConstructor
public class RatingDisclosure {

  private final RatingReporters reporters;

  /**
   * Takes the aggregates of too few members out of an answer.
   *
   * @param answer the answer
   * @param walk how to reach its aggregates
   * @param <T> the kind of answer
   * @return the answer; an aggregate it lacks says no more than that too few members reported
   */
  @NotNull
  public <T> T of(@NotNull T answer, @NotNull Walk<T> walk) {
    Set<RatingObject> rated = new HashSet<>();
    T unchanged =
        walk.over(
            answer,
            rating -> {
              rated.add(rating.object());
              return true;
            });
    return rated.isEmpty() ? unchanged : walk.over(answer, reporters.enoughFor(rated));
  }

  /**
   * Reaches every aggregate of an answer.
   *
   * @param <T> the kind of answer
   */
  @FunctionalInterface
  public interface Walk<T> {

    /**
     * Rebuilds an answer without the aggregates that may not be shown.
     *
     * @param answer the answer
     * @param shown whether an aggregate may be shown; it is asked about each one
     * @return the answer
     */
    @NotNull
    T over(@NotNull T answer, @NotNull Predicate<RatingAggregate> shown);
  }
}
