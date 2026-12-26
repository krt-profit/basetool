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

import java.time.Instant;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * When the prices of the data in force were last synced (REQ-TXCH-013).
 *
 * @param dataVersion the version of that data
 * @param syncedAt when, or {@code null} when nobody knows
 */
public record PriceSync(@NotNull String dataVersion, @Nullable Instant syncedAt) {

  /**
   * Tells how old the prices behind a stored figure are.
   *
   * @param version the data version the figure was computed on
   * @return when they were last synced, or {@code null} when that data is not in force any more or
   *     nobody knows
   */
  @Nullable
  public Instant of(@NotNull String version) {
    return dataVersion.equals(version) ? syncedAt : null;
  }
}
