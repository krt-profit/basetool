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

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The quality of one recipe position of a part, as others than the owner read it (REQ-LOADOUT-034).
 *
 * @param slot the path of the slot
 * @param name the name of the ingredient slot, or {@code null} without one
 * @param number its place in the recipe, from 1
 * @param numbered whether another position of the recipe has the same name
 * @param quality the quality
 */
@DtoMirror
public record SlotQualityDto(
    @NotNull String slot, @Nullable String name, int number, boolean numbered, int quality) {}
