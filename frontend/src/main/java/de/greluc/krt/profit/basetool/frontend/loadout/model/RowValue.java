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

package de.greluc.krt.profit.basetool.frontend.loadout.model;

import org.jetbrains.annotations.NotNull;

/**
 * One key value of a part, in a row of the slot table or of the part dialog.
 *
 * @param labelKey the message key of its label
 * @param text the formatted value with its unit
 * @param amount the plain number, which the part dialog sorts by
 * @param estimated whether it rests on an assumption (REQ-LCALC-001)
 */
public record RowValue(
    @NotNull String labelKey, @NotNull String text, double amount, boolean estimated) {}
