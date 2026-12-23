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

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The way between two points of a leg.
 *
 * @param kind how it is flown
 * @param metres its length, zero through a tunnel
 * @param tunnel the tunnel in flying direction, or {@code null} for any other way
 */
public record TradeRouteLegSection(
    @NotNull Kind kind, double metres, @Nullable TradeRouteTunnel tunnel) {

  /** How a section is flown. */
  public enum Kind {
    /** A quantum jump along a straight line. */
    JUMP,
    /** The way over the surface of a body. */
    ARC,
    /** The way through a jump tunnel. */
    CROSSING
  }
}
