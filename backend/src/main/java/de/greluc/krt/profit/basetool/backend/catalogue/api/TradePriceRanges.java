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

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** Tells between which prices the terminals moved since the last patch (REQ-TRADE-199). */
public interface TradePriceRanges {

  /**
   * Reads the ranges of every commodity priced at some terminals, as of now.
   *
   * @param terminalIds the terminals
   * @param patchLiveSince the time the last recorded patch went live, or {@code null} without one
   * @return one entry per terminal and commodity, in no order
   */
  @NotNull
  @Unmodifiable
  List<TradePriceRange> at(@NotNull Set<UUID> terminalIds, @Nullable Instant patchLiveSince);
}
