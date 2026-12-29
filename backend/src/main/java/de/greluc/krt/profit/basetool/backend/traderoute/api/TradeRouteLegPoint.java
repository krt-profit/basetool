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

import de.greluc.krt.profit.basetool.backend.kernel.GameText;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A point a leg passes.
 *
 * @param starmapObjectId the object of the starmap, or {@code null} when none the member may see
 *     stands there (REQ-TRADE-189)
 * @param name the object's English name; without an object that of the terminal or the gateway
 *     missing there, or {@code null} for a point nothing names (REQ-TRADE-187)
 * @param nameDe the object's German name, or {@code null} without one
 */
public record TradeRouteLegPoint(
    @Nullable UUID starmapObjectId,
    @GameText @Nullable String name,
    @GameText @Nullable String nameDe) {

  /** A point without an object of the starmap that nothing names. */
  public static final TradeRouteLegPoint GAP = new TradeRouteLegPoint(null, null, null);

  /**
   * Names a point without an object of the starmap.
   *
   * @param name the terminal or the gateway that belongs there
   * @return the point
   */
  @NotNull
  public static TradeRouteLegPoint gap(@NotNull String name) {
    return new TradeRouteLegPoint(null, name, null);
  }
}
