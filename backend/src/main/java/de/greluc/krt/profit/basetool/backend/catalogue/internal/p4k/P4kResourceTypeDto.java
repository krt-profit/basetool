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
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One entry of {@code resourceTypes}, the {@code ResourceType} a commodity's {@code subtypeGuid}
 * names and the SC Wiki keys a commodity by (REQ-P4K-070), imported as its own row (REQ-P4K-113);
 * its thumbnails, media and properties are skipped.
 *
 * @param guid the Record GUID
 * @param className the Record name, e.g. {@code Slam}
 * @param recordPath the record path without {@code .xml}
 * @param identityOrigin the origin of the GUID, the class name and the record path
 * @param name the localised name
 * @param groupGuids the GUIDs of the resource groups that list the type, with the strictest origin
 *     of the list and its GUIDs (REQ-P4K-085)
 * @param validateDefaultCargoBox whether the game checks the default cargo box of the type; the
 *     absent value when the catalogue states none
 * @param cargoContainers the default cargo containers in the catalogue's order, a slot without an
 *     entity class kept
 */
public record P4kResourceTypeDto(
    @Nullable String guid,
    @Nullable String className,
    @Nullable String recordPath,
    @NotNull P4kValueOrigin identityOrigin,
    @Nullable P4kLocalisedText name,
    @NotNull P4kSourced<List<String>> groupGuids,
    @NotNull P4kSourced<Boolean> validateDefaultCargoBox,
    @NotNull P4kSourced<List<P4kResourceTypeCargoContainer>> cargoContainers)
    implements P4kRecord {}
