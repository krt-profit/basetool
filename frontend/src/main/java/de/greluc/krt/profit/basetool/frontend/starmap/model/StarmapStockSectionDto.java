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

package de.greluc.krt.profit.basetool.frontend.starmap.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.BackendEnumAsString;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;

/**
 * Frontend mirror of the backend {@code StarmapStockSectionDto}: what one source holds at a place
 * (REQ-MAP-020).
 *
 * @param section the section, e.g. {@code OWN_LAGER}
 * @param block whose stock it is, {@code OWN} or {@code UNIT}
 * @param allUnits whether the rows come from all of the caller's org units instead of one
 * @param entries how many entries the rows stand for on all pages
 * @param totalRows how many rows there are on all pages
 * @param rows the rows of this page
 */
@DtoMirror
public record StarmapStockSectionDto(
    @BackendEnumAsString String section,
    @BackendEnumAsString String block,
    boolean allUnits,
    long entries,
    long totalRows,
    List<MapStockRow> rows) {}
