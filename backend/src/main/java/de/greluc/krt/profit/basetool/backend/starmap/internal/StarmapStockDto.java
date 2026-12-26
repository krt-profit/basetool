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

import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * What the caller finds at a place in stock (REQ-MAP-020).
 *
 * @param entries how many entries there are, an own one that a unit holds counted once
 * @param sections the sections with entries, in their order, each with its first rows
 */
public record StarmapStockDto(long entries, @NotNull List<StarmapStockSectionDto> sections) {}
