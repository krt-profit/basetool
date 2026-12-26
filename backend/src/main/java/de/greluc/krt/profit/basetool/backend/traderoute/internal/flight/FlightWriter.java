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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flight;

import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightDevice;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Who changes a flight and on what.
 *
 * @param owner the member and the channel
 * @param device the kind of device a page named, or {@code null} without one
 */
public record FlightWriter(@NotNull JobOwner owner, @Nullable FlightDevice device) {

  /**
   * Names a member who writes without a device.
   *
   * @param owner the member and the channel
   * @return the writer
   */
  @NotNull
  public static FlightWriter of(@NotNull JobOwner owner) {
    return new FlightWriter(owner, null);
  }
}
