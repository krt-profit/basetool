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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import org.jetbrains.annotations.NotNull;

/**
 * What the catalogue states about quantum travel to and past a starmap object (REQ-P4K-034); every
 * radius is in metres, an explicit zero included.
 *
 * @param obstructionRadius the radius a jump line must not cross
 * @param arrivalRadius the distance from the object at which a jump ends
 * @param adoptionRadius the radius within which the object is the traveller's location
 * @param destination whether the object's type is a quantum-travel destination
 * @param ignoredAsObstacle whether routing ignores objects of the object's type as obstacles
 * @param blocked whether the object itself is closed to quantum travel
 */
public record P4kStarmapTravel(
    @NotNull P4kSourced<Double> obstructionRadius,
    @NotNull P4kSourced<Double> arrivalRadius,
    @NotNull P4kSourced<Double> adoptionRadius,
    @NotNull P4kSourced<Boolean> destination,
    @NotNull P4kSourced<Boolean> ignoredAsObstacle,
    @NotNull P4kSourced<Boolean> blocked) {}
