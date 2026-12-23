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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.cargo;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The hold and the cash one ship trades with.
 *
 * @param scu the SCU it carries at most
 * @param capital the cash it starts with in hundredths of an aUEC, or {@code null} for unlimited
 */
public record CargoHold(int scu, @Nullable Long capital) {

  /**
   * Whether the ship can pay for a plan.
   *
   * @param plan the plan
   * @return {@code false} when some purchase needs more cash than the ship has by then
   */
  public boolean pays(@NotNull CargoPlan plan) {
    return capital == null || plan.peakOutlay() <= capital;
  }
}
