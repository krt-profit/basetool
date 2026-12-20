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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import org.jetbrains.annotations.NotNull;

/**
 * One stored stat base value of an item (REQ-P4K-030, REQ-CATX-013).
 *
 * @param property the {@link BlueprintStatProperty} constant's name
 * @param value the base value in the property's unit
 * @param source the {@link GameItemStatSource} constant's name, {@code P4K} or {@code SCWIKI}
 * @param origin the value's own attested origin; {@link P4kValueOrigin#ENCRYPTED} for an SC Wiki
 *     value and for an unattested one
 */
public record CatalogueItemStatValue(
    @NotNull String property,
    double value,
    @NotNull String source,
    @NotNull P4kValueOrigin origin) {}
