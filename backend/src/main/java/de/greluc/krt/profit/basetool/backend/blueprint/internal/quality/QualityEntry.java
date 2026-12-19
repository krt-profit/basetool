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

package de.greluc.krt.profit.basetool.backend.blueprint.internal.quality;

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePosition;
import org.jetbrains.annotations.NotNull;

/**
 * The quality a member chose for one recipe position (p4kx formula version 1, "Quality key").
 *
 * @param position the recipe position
 * @param quality the quality as given; valid only as an integer from 0 through 1000
 */
public record QualityEntry(@NotNull BlueprintRecipePosition position, double quality) {}
