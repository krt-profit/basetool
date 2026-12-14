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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A commodity of the catalogue, with the fields the import writes or matches on; each stored value
 * carries its origin (REQ-P4K-085).
 *
 * @param guid the Record GUID, the commodity's identity
 * @param className the Record name
 * @param recordPath the record path without {@code .xml}
 * @param identityOrigin the origin of the GUID, the class name and the record path
 * @param name the localised name
 * @param description the localised description, a game text
 * @param typeGuid the GUID of its resource group
 * @param subtypeGuid the GUID of its {@code ResourceType}, an n:1 join and not a key
 * @param densityGramsPerCubicCentimetre the density in g/cm³
 * @param refinedSubtypeGuid the {@code ResourceType} it refines into
 */
public record P4kCommodityDto(
    @Nullable String guid,
    @Nullable String className,
    @Nullable String recordPath,
    @NotNull P4kValueOrigin identityOrigin,
    @Nullable P4kLocalisedText name,
    @Nullable P4kLocalisedText description,
    @NotNull P4kSourced<String> typeGuid,
    @NotNull P4kSourced<String> subtypeGuid,
    @NotNull P4kSourced<Double> densityGramsPerCubicCentimetre,
    @NotNull P4kSourced<String> refinedSubtypeGuid)
    implements P4kRecord {}
