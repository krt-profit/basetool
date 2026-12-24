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

package de.greluc.krt.profit.basetool.backend.starmap.api;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One page of what a source holds at a place.
 *
 * @param rows the rows of the page
 * @param totalRows how many rows there are on all pages
 * @param entries how many entries the rows stand for on all pages
 * @param ownEntries how many of a unit's entries are the caller's own, which their own section
 *     counts as well
 * @param allUnits whether the rows come from all of the caller's org units instead of one
 */
public record MapStockPage(
    @NotNull @Unmodifiable List<MapStockRow> rows,
    long totalRows,
    long entries,
    long ownEntries,
    boolean allUnits) {

  /** What a source answers when the caller finds nothing there or may not open its page. */
  public static final MapStockPage EMPTY = new MapStockPage(List.of(), 0, 0, 0, false);

  /** Copies the rows. */
  public MapStockPage {
    rows = List.copyOf(rows);
  }

  /**
   * Builds a page of the caller's own stock, whose rows each stand for one entry.
   *
   * @param rows the rows of the page
   * @param total how many there are on all pages
   * @return the page
   */
  @NotNull
  public static MapStockPage own(@NotNull List<MapStockRow> rows, long total) {
    return new MapStockPage(rows, total, total, 0, false);
  }
}
