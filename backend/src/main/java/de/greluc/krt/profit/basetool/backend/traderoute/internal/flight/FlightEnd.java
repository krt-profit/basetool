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

import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightOutcome;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/** Why a flight ends (REQ-TRADE-149). */
@Getter
@RequiredArgsConstructor
public enum FlightEnd {
  /** Its pilot completed it at the last stop. */
  FINISHED(FlightOutcome.FINISHED),
  /** Somebody gave it up. */
  ABANDONED(FlightOutcome.ABANDONED),
  /** Nobody wrote to it for too long. */
  EXPIRED(FlightOutcome.EXPIRED),
  /** Its mission was completed, cancelled or deleted (REQ-TRADE-136). */
  MISSION_ENDED(FlightOutcome.ABANDONED);

  /** What the history says about it. */
  @NotNull private final FlightOutcome outcome;
}
