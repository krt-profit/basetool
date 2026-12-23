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

import de.greluc.krt.profit.basetool.backend.travel.api.ClosureReason;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * How a leg differs from the one that would be flown if nothing were closed (REQ-TRADE-030).
 *
 * @param closed the closed tunnels that leg would take, in flying order
 * @param extraSeconds how much longer the leg takes, or {@code null} without a known drive
 * @param extraMetres how much farther the leg is
 */
public record TradeRouteDetour(
    @NotNull @Unmodifiable List<Closure> closed,
    @Nullable Double extraSeconds,
    double extraMetres) {

  /** Copies the list. */
  public TradeRouteDetour {
    closed = List.copyOf(closed);
  }

  /**
   * A tunnel the leg must not take.
   *
   * @param tunnel the tunnel
   * @param reason why it is closed
   */
  public record Closure(@NotNull TradeRouteTunnel tunnel, @NotNull ClosureReason reason) {}
}
