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

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintModifierValueKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePosition;
import org.jetbrains.annotations.NotNull;

/**
 * One modifier of an active recipe position, bound to the value it changes (REQ-INV-074).
 *
 * @param position the recipe position whose quality drives it
 * @param propertyId the gameplay property the modifier names
 * @param target the value the property changes, e.g. a stat key
 * @param valueKind whether its values are factors or summands
 * @param curve its value over the quality
 */
public record QualityContribution(
    @NotNull BlueprintRecipePosition position,
    @NotNull String propertyId,
    @NotNull String target,
    @NotNull BlueprintModifierValueKind valueKind,
    @NotNull QualityCurve curve) {}
