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

import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The minutes a member plans for a stop, the defaults where they set none.
 *
 * @param version the version of the member's own values, 0 while they set none
 * @param stopOverheads the minutes per stop, for every kind
 * @param convoySurcharges the minutes per further ship of a convoy, for every kind
 */
public record MemberStopMinutes(
    long version,
    @NotNull @Unmodifiable Map<LocationKind, Integer> stopOverheads,
    @NotNull @Unmodifiable Map<LocationKind, Integer> convoySurcharges) {

  /** Copies the maps. */
  public MemberStopMinutes {
    stopOverheads = Map.copyOf(stopOverheads);
    convoySurcharges = Map.copyOf(convoySurcharges);
  }
}
