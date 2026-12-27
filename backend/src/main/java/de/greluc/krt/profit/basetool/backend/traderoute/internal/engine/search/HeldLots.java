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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The cargo an append leaves as it is: everything bought before a landing (REQ-TRADE-056). What is
 * still aboard there may find another buyer.
 *
 * @param openFrom the first landing at which something new is bought
 * @param lots the cargo of the route so far, at the landings of the new one
 */
public record HeldLots(int openFrom, @NotNull @Unmodifiable List<WantedLot> lots) {

  /** Copies the lots. */
  public HeldLots {
    lots = List.copyOf(lots);
  }
}
