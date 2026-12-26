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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The largest ship a jump tunnel admits, in ascending order (REQ-P4K-034): the game's landing pad
 * sizes with one step below the smallest.
 */
@RequiredArgsConstructor
public enum JumpTunnelSize {

  /**
   * Below every ship size of the Basetool, so the tunnel is closed to all ships (REQ-TRADE-031).
   */
  TINY(null),

  /** Extra small. */
  XS(LandingPadSize.XS),

  /** Small. */
  S(LandingPadSize.S),

  /** Medium. */
  M(LandingPadSize.M),

  /** Large. */
  L(LandingPadSize.L),

  /** Extra large. */
  XL(LandingPadSize.XL);

  /** The largest ship that fits, or {@code null} when none does. */
  @Nullable private final LandingPadSize largestShip;

  /**
   * Whether a ship fits through the tunnel.
   *
   * @param ship the ship's size
   * @return {@code true} when the ship is no larger than the tunnel takes
   */
  public boolean admits(@NotNull LandingPadSize ship) {
    return largestShip != null && ship.compareTo(largestShip) <= 0;
  }

  /**
   * Reads a size by its code.
   *
   * @param code the code, e.g. {@code XL}
   * @return the size, or {@code null} for an unknown code
   */
  @Nullable
  public static JumpTunnelSize parse(@NotNull String code) {
    for (JumpTunnelSize size : values()) {
      if (size.name().equals(code)) {
        return size;
      }
    }
    return null;
  }
}
