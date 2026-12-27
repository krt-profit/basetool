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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.edit;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import org.jetbrains.annotations.NotNull;

/**
 * A stored route that is computed anew.
 *
 * @param job the job that computes it
 * @param state how much of the stored route still stands
 */
public record ReopenedRoute(@NotNull RouteJob job, @NotNull State state) {

  /** How much of a stored route still stands. */
  public enum State {
    /** Every stop and every ship can be computed. */
    COMPUTABLE,
    /** A hangar ship is gone and counts as its type. */
    SHIP_AS_TYPE,
    /** The route cannot be computed, so the old snapshot stays. */
    NOT_COMPUTABLE
  }
}
