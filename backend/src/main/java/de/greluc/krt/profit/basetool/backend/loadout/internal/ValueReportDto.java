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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One open report about a value, for administrators.
 *
 * @param id the report
 * @param reporter who made it
 * @param calculated the calculator's value
 * @param shown what the member saw in the game
 * @param text the member's sentence, or {@code null}
 * @param setup what the value was computed from
 * @param reportedAt when it was made
 */
public record ValueReportDto(
    @NotNull UUID id,
    @NotNull ReportMemberDto reporter,
    double calculated,
    double shown,
    @Nullable String text,
    @NotNull ReportedSetup setup,
    @NotNull Instant reportedAt) {

  /**
   * Leaves the text out.
   *
   * @return the masked text
   */
  @Override
  public @NotNull String toString() {
    return "ValueReportDto[id=" + id + "]";
  }
}
