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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/** What a member's report rates (REQ-TRADE-115). */
public enum RatingScale {
  /** The danger of a place, from 1 safe to 5 very high. */
  DANGER,
  /** The bugs of a commodity terminal, from 1 working to 5 unusable. */
  BUGS,
  /**
   * The stock or demand of a commodity at a terminal: 100 as shown or more, 50 less than shown, 0
   * nothing there.
   */
  AVAILABILITY;

  /**
   * Lists what a report on this scale can say.
   *
   * @return the values in the order of the scale
   */
  @NotNull
  @Unmodifiable
  public List<Integer> steps() {
    return switch (this) {
      case DANGER, BUGS -> List.of(1, 2, 3, 4, 5);
      case AVAILABILITY -> List.of(100, 50, 0);
    };
  }

  /**
   * Whether a patch change ends the reports of this scale (REQ-TRADE-122).
   *
   * @return {@code false} for danger, which outlasts a patch
   */
  public boolean endsWithPatch() {
    return this != DANGER;
  }
}
