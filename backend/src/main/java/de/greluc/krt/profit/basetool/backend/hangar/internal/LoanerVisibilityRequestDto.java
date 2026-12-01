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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import jakarta.validation.constraints.NotNull;

/**
 * Write payload that hides or shows one loaner (REQ-HANGAR-044). It carries no version: the mark is
 * set or cleared as a whole, under the member's loaner lock.
 *
 * @param hidden {@code true} to hide the loaner, {@code false} to show it again
 */
public record LoanerVisibilityRequestDto(@NotNull Boolean hidden) {}
