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

package de.greluc.krt.profit.basetool.backend.starmap.internal;

import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockBlock;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockPage;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockRow;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockSection;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * What one source holds at a place (REQ-MAP-020).
 *
 * @param section the section
 * @param block whose stock it is
 * @param allUnits whether the rows come from all of the caller's org units instead of one
 * @param entries how many entries the rows stand for on all pages
 * @param totalRows how many rows there are on all pages
 * @param rows the rows of this page
 */
public record StarmapStockSectionDto(
    @NotNull MapStockSection section,
    @NotNull MapStockBlock block,
    boolean allUnits,
    long entries,
    long totalRows,
    @NotNull List<MapStockRow> rows) {

  /**
   * Shows what a source answered.
   *
   * @param section its section
   * @param page the answer
   * @return the section
   */
  @NotNull
  static StarmapStockSectionDto of(@NotNull MapStockSection section, @NotNull MapStockPage page) {
    return new StarmapStockSectionDto(
        section,
        section.getBlock(),
        page.allUnits(),
        page.entries(),
        page.totalRows(),
        page.rows());
  }
}
