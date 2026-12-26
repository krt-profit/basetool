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

package de.greluc.krt.profit.basetool.backend.travel.api;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * How a leg differs from the one that would be flown if nothing were closed (REQ-TRADE-030).
 *
 * @param closed the closed tunnels that leg would take, in flying order
 * @param extraSeconds how much longer the leg takes, or {@code null} without a ship
 * @param extraMetres how much farther the leg is; below zero when the faster leg is the longer one
 */
public record Detour(
    @NotNull @Unmodifiable List<ClosedTunnel> closed,
    @Nullable Double extraSeconds,
    double extraMetres) {

  /** Copies the list. */
  public Detour {
    closed = List.copyOf(closed);
  }
}
