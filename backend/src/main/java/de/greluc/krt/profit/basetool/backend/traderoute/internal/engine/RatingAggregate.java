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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine;

import java.math.BigDecimal;
import org.jetbrains.annotations.NotNull;

/**
 * What the members' reports say about one object on one scale.
 *
 * @param value the mean of a danger or bug scale, or the availability in percent
 * @param members how many members' reports count
 * @param minimumMembers from how many members on a threshold applies (REQ-TRADE-125)
 */
public record RatingAggregate(@NotNull BigDecimal value, int members, int minimumMembers) {

  /**
   * Whether enough members reported for a threshold to apply.
   *
   * @return {@code true} from the minimum count on
   */
  public boolean isConclusive() {
    return members >= minimumMembers;
  }
}
